package transform;

import soot.*;
import soot.jimple.*;
import analysis.CustomCallGraph;
import analysis.HotMethodDetector;
import config.OptimizationConfig;
import java.util.*;

public class MethodInliner {

    private final CustomCallGraph   callGraph;
    private final HotMethodDetector hotDetector;

    private int totalInlineAttempts = 0;
    private int successfulInlines   = 0;
    private int failedInlines       = 0;

    private int resolvedByCHARTA  = 0;
    private int resolvedByVTA     = 0;
    private int resolvedByLocalPT = 0;
    private int resolvedStatic    = 0;

    private final Set<String> inliningStack = new HashSet<>();
    private final Set<String> inlinedMethods = new HashSet<>();

    public MethodInliner(CustomCallGraph callGraph, HotMethodDetector hotDetector) {
        this.callGraph   = callGraph;
        this.hotDetector = hotDetector;
    }

    public void inlineAll(Collection<SootClass> classes) {
        System.out.println("\n  [Inliner] Starting inlining pass...");

        boolean changed;
        int pass = 0;

        do {
            changed = false;
            pass++;
            if (OptimizationConfig.VERBOSE) {
                System.out.println("  [Inliner] Pass " + pass);
            }

            for (SootClass sc : new ArrayList<>(classes)) {
                if (!sc.isApplicationClass()) continue;

                for (SootMethod method : new ArrayList<>(sc.getMethods())) {
                    if (!method.isConcrete()) continue;
                    try {
                        if (inlineInMethod(method)) {
                            changed = true;
                        }
                    } catch (Exception e) {
                        if (OptimizationConfig.VERBOSE) {
                            System.err.println("    [Inliner] Skipping "
                                + method.getName() + ": " + e.getMessage());
                        }
                    }
                }
            }

        } while (changed && pass < OptimizationConfig.MAX_INLINE_DEPTH);

        System.out.println("  [Inliner] Completed in " + pass + " pass(es).");
    }

    private boolean inlineInMethod(SootMethod caller) {
        boolean anyInlined = false;

        boolean localChanged;
        do {
            localChanged = false;

            Body body = caller.retrieveActiveBody();

            List<Stmt> callSites = new ArrayList<>();
            for (Unit unit : body.getUnits()) {
                if (unit instanceof Stmt && ((Stmt) unit).containsInvokeExpr()) {
                    callSites.add((Stmt) unit);
                }
            }

            for (Stmt stmt : callSites) {
                if (!body.getUnits().contains(stmt)) continue;

                InvokeExpr invoke = stmt.getInvokeExpr();
                totalInlineAttempts++;

                SootMethod callee = null;
                CustomCallGraph.ResolutionTier tier = null;

                if (invoke instanceof StaticInvokeExpr) {
                    callee = invoke.getMethod();
                    tier = CustomCallGraph.ResolutionTier.CHA_RTA;
                    resolvedStatic++;

                } else if (invoke instanceof VirtualInvokeExpr
                        || invoke instanceof InterfaceInvokeExpr) {
                    callee = callGraph.resolveMonomorphic(body, stmt);
                    if (callee != null) {
                        tier = callGraph.getResolutionTier(stmt);
                        if (tier == CustomCallGraph.ResolutionTier.CHA_RTA) {
                            resolvedByCHARTA++;
                        } else if (tier == CustomCallGraph.ResolutionTier.VTA) {
                            resolvedByVTA++;
                        } else if (tier == CustomCallGraph.ResolutionTier.LOCAL_PT) {
                            resolvedByLocalPT++;
                        }
                    }
                }

                if (callee == null) {
                    failedInlines++;
                    continue;
                }

                if (!OptimizationConfig.INLINE_COLD_METHODS
                        && !hotDetector.isHotMethod(callee)) {
                    failedInlines++;
                    if (OptimizationConfig.VERBOSE) {
                        System.out.println("    [SKIP] cold: " + callee.getName());
                    }
                    continue;
                }

                if (!isSafeToInline(callee, caller)) {
                    failedInlines++;
                    if (OptimizationConfig.VERBOSE) {
                        System.out.println("    [SKIP] unsafe: " + callee.getName());
                    }
                    continue;
                }

                String calleeSig = callee.getSignature();
                if (inliningStack.contains(calleeSig)) {
                    failedInlines++;
                    if (OptimizationConfig.VERBOSE) {
                        System.out.println("    [SKIP] recursion: " + callee.getName());
                    }
                    continue;
                }

                try {
                    inliningStack.add(calleeSig);
                    performInline(body, stmt, invoke, callee);
                    inliningStack.remove(calleeSig);

                    successfulInlines++;
                    inlinedMethods.add(calleeSig);
                    localChanged = true;
                    anyInlined   = true;

                    System.out.println("    [INLINE] "
                        + caller.getDeclaringClass().getShortName() + "."
                        + caller.getName()
                        + " -> "
                        + callee.getDeclaringClass().getShortName() + "."
                        + callee.getName()
                        + " [" + tier + "]");

                } catch (Exception e) {
                    inliningStack.remove(calleeSig);
                    failedInlines++;
                    if (OptimizationConfig.VERBOSE) {
                        System.err.println("    [FAILED] " + callee.getName()
                            + ": " + e.getMessage());
                    }
                }
            }

        } while (localChanged);

        return anyInlined;
    }

    private boolean isSafeToInline(SootMethod callee, SootMethod caller) {
        if (!callee.getDeclaringClass().isApplicationClass()) return false;
        if (!caller.getDeclaringClass().isApplicationClass()) return false;

        if (callee == caller)           return false;
        if (callee.isNative())          return false;
        if (callee.isAbstract())        return false;
        if (callee.isSynchronized())    return false;
        if (!callee.isConcrete())       return false;
        if (!callee.hasActiveBody())    return false;

        Body calleeBody;
        try {
            calleeBody = callee.retrieveActiveBody();
        } catch (Exception e) {
            return false;
        }

        if (calleeBody.getUnits().size() > OptimizationConfig.MAX_INLINE_SIZE) {
            return false;
        }

        if (!OptimizationConfig.INLINE_WITH_EXCEPTIONS
                && !calleeBody.getTraps().isEmpty()) {
            return false;
        }

        if (!callee.getDeclaringClass().equals(caller.getDeclaringClass())) {
            if (calleeAccessesPrivateMembers(calleeBody, caller.getDeclaringClass())) {
                return false;
            }
        }

        if (containsMonitorOperations(calleeBody)) {
            return false;
        }

        return true;
    }

    private boolean calleeAccessesPrivateMembers(Body calleeBody,
                                                  SootClass callerClass) {
        for (Unit u : calleeBody.getUnits()) {
            if (!(u instanceof Stmt)) continue;
            Stmt s = (Stmt) u;

            for (ValueBox box : s.getUseAndDefBoxes()) {
                Value v = box.getValue();
                if (v instanceof FieldRef) {
                    SootField f = ((FieldRef) v).getField();
                    if (f.isPrivate() && !f.getDeclaringClass().equals(callerClass)) {
                        return true;
                    }
                }
            }

            if (s.containsInvokeExpr()) {
                SootMethod m = s.getInvokeExpr().getMethod();
                if (m.isPrivate() && !m.getDeclaringClass().equals(callerClass)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean containsMonitorOperations(Body body) {
        for (Unit u : body.getUnits()) {
            if (u instanceof MonitorStmt) return true;
        }
        return false;
    }

    private void performInline(Body callerBody, Stmt callStmt,
                                InvokeExpr invoke, SootMethod callee) {

        Body calleeBody = (Body) callee.getActiveBody().clone();
        PatchingChain<Unit> callerUnits = callerBody.getUnits();
        String prefix = "inl_" + callee.getName() + "_"
                      + System.identityHashCode(callStmt) + "_";

        Map<Local, Local> localMap = new HashMap<>();
        for (Local l : calleeBody.getLocals()) {
            Local fresh = Jimple.v().newLocal(prefix + l.getName(), l.getType());
            callerBody.getLocals().add(fresh);
            localMap.put(l, fresh);
        }

        Map<Value, Value> substMap = new HashMap<>();
        for (Unit u : calleeBody.getUnits()) {
            if (!(u instanceof IdentityStmt)) continue;
            IdentityStmt id = (IdentityStmt) u;
            Value rhs = id.getRightOp();
            if (rhs instanceof ThisRef && invoke instanceof InstanceInvokeExpr) {
                substMap.put(id.getLeftOp(),
                    ((InstanceInvokeExpr) invoke).getBase());
            } else if (rhs instanceof ParameterRef) {
                int idx = ((ParameterRef) rhs).getIndex();
                if (idx < invoke.getArgCount()) {
                    substMap.put(id.getLeftOp(), invoke.getArg(idx));
                }
            }
        }

        Local returnLocal = null;
        if (!(callee.getReturnType() instanceof VoidType)) {
            returnLocal = Jimple.v().newLocal(prefix + "ret", callee.getReturnType());
            callerBody.getLocals().add(returnLocal);
        }
        Unit exitNop = Jimple.v().newNopStmt();

        List<Unit> clonedUnits = new ArrayList<>();
        Map<Unit, Unit> unitMap = new HashMap<>();

        for (Unit u : calleeBody.getUnits()) {
            Unit mapped;

            if (u instanceof IdentityStmt) {
                IdentityStmt id = (IdentityStmt) u;
                if (id.getRightOp() instanceof ThisRef
                 || id.getRightOp() instanceof ParameterRef) {
                    mapped = Jimple.v().newNopStmt();
                    clonedUnits.add(mapped);
                    unitMap.put(u, mapped);
                    continue;
                }
            }

            if (u instanceof ReturnStmt) {
                List<Unit> retUnits = new ArrayList<>();
                if (returnLocal != null) {
                    Value retVal = applySubst(
                        ((ReturnStmt) u).getOp(), localMap, substMap);
                    retUnits.add(Jimple.v().newAssignStmt(returnLocal, retVal));
                }
                GotoStmt g = Jimple.v().newGotoStmt(exitNop);
                retUnits.add(g);
                Unit firstRet = null;
                for (Unit ru : retUnits) {
                    clonedUnits.add(ru);
                    if (firstRet == null) firstRet = ru;
                }
                unitMap.put(u, firstRet != null ? firstRet : g);
                continue;
            }

            if (u instanceof ReturnVoidStmt) {
                Unit g = Jimple.v().newGotoStmt(exitNop);
                clonedUnits.add(g);
                unitMap.put(u, g);
                continue;
            }

            mapped = (Unit) u.clone();
            applySubstToUnit(mapped, localMap, substMap);
            clonedUnits.add(mapped);
            unitMap.put(u, mapped);
        }

        for (Unit c : clonedUnits) {
            if (c instanceof GotoStmt) {
                Unit target = ((GotoStmt) c).getTarget();
                Unit fixed  = unitMap.get(target);
                if (fixed != null) ((GotoStmt) c).setTarget(fixed);
            }
            if (c instanceof IfStmt) {
                Unit target = ((IfStmt) c).getTarget();
                Unit fixed  = unitMap.get(target);
                if (fixed != null) ((IfStmt) c).setTarget(fixed);
            }
            if (c instanceof SwitchStmt) {
                SwitchStmt sw = (SwitchStmt) c;
                @SuppressWarnings("unchecked")
                List<Unit> targets = sw.getTargets();
                for (int i = 0; i < targets.size(); i++) {
                    Unit fixed = unitMap.get(targets.get(i));
                    if (fixed != null) sw.setTarget(i, fixed);
                }
                Unit fixedDef = unitMap.get(sw.getDefaultTarget());
                if (fixedDef != null) sw.setDefaultTarget(fixedDef);
            }
        }

        for (Unit c : clonedUnits) {
            callerUnits.insertBefore(c, callStmt);
        }
        callerUnits.insertBefore(exitNop, callStmt);

        if (returnLocal != null && callStmt instanceof AssignStmt) {
            Value lhs = ((AssignStmt) callStmt).getLeftOp();
            callerUnits.insertBefore(
                Jimple.v().newAssignStmt(lhs, returnLocal), callStmt);
        }

        callerUnits.remove(callStmt);
    }

    private Value applySubst(Value v,
                              Map<Local, Local>  localMap,
                              Map<Value, Value>  substMap) {
        if (substMap.containsKey(v)) return substMap.get(v);
        if (v instanceof Local && localMap.containsKey(v)) return localMap.get(v);
        return v;
    }

    private void applySubstToUnit(Unit u,
                                   Map<Local, Local> localMap,
                                   Map<Value, Value> substMap) {
        for (ValueBox box : u.getUseAndDefBoxes()) {
            Value v = box.getValue();
            if (substMap.containsKey(v)) {
                box.setValue(substMap.get(v));
            } else if (v instanceof Local && localMap.containsKey(v)) {
                box.setValue(localMap.get(v));
            }
        }
    }

    public Map<String, Integer> getStats() {
        Map<String, Integer> stats = new LinkedHashMap<>();
        stats.put("attempts",     totalInlineAttempts);
        stats.put("successful",   successfulInlines);
        stats.put("failed",       failedInlines);
        stats.put("byStatic",     resolvedStatic);
        stats.put("byCHARTA",     resolvedByCHARTA);
        stats.put("byVTA",        resolvedByVTA);
        stats.put("byLocalPT",    resolvedByLocalPT);
        stats.put("uniqueInlined", inlinedMethods.size());
        return stats;
    }

    public int getSuccessfulInlines()   { return successfulInlines; }
    public Set<String> getInlinedMethods() { return inlinedMethods; }

}