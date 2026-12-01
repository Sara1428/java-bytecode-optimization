package analysis;

import soot.*;
import soot.jimple.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class CustomCallGraph {

    private final Map<Stmt, Set<SootMethod>> chaTargetsCache = new ConcurrentHashMap<>();
    private final Map<Stmt, SootMethod> vtaRefinedCache = new ConcurrentHashMap<>();
    private final Set<Type> instantiatedTypes = ConcurrentHashMap.newKeySet();
    private final Map<SootField, Set<Type>> fieldTypes = new HashMap<>();

    public enum ResolutionTier { CHA_RTA, VTA, LOCAL_PT, UNRESOLVED }
    private final Map<Stmt, ResolutionTier> resolutionSource = new ConcurrentHashMap<>();

    public void build() {
        collectReachableTypes();
        collectFieldTypes();
        buildCHATargets();
        buildRTARefinement();
        buildVTARefinement();
    }

    private void collectReachableTypes() {
        for (SootClass sc : Scene.v().getApplicationClasses()) {
            if (!sc.isAbstract() && !sc.isInterface()) {
                instantiatedTypes.add(sc.getType());
            }
        }
    }

    private void collectFieldTypes() {
        for (SootClass sc : Scene.v().getApplicationClasses()) {
            for (SootMethod method : sc.getMethods()) {
                if (!method.isConcrete()) continue;
                try {
                    Body body = method.retrieveActiveBody();
                    for (Unit unit : body.getUnits()) {
                        if (!(unit instanceof AssignStmt)) continue;
                        AssignStmt assign = (AssignStmt) unit;
                        Value lhs = assign.getLeftOp();
                        Value rhs = assign.getRightOp();
                        
                        if (lhs instanceof InstanceFieldRef && rhs instanceof NewExpr) {
                            SootField field = ((InstanceFieldRef) lhs).getField();
                            Type newType = ((NewExpr) rhs).getBaseType();
                            fieldTypes.computeIfAbsent(field, k -> new HashSet<>()).add(newType);
                        }
                    }
                } catch (Exception e) {}
            }
        }
    }

    private void buildCHATargets() {
        FastHierarchy hierarchy = Scene.v().getOrMakeFastHierarchy();
        
        for (SootClass sc : Scene.v().getApplicationClasses()) {
            if (!sc.isApplicationClass()) continue;

            for (SootMethod method : sc.getMethods()) {
                if (!method.isConcrete()) continue;
                
                try {
                    Body body = method.retrieveActiveBody();
                    for (Unit unit : body.getUnits()) {
                        if (!(unit instanceof Stmt)) continue;
                        Stmt stmt = (Stmt) unit;
                        if (!stmt.containsInvokeExpr()) continue;

                        InvokeExpr invoke = stmt.getInvokeExpr();
                        if (!(invoke instanceof VirtualInvokeExpr) && 
                            !(invoke instanceof InterfaceInvokeExpr)) continue;

                        SootMethod declared = invoke.getMethod();
                        SootClass declClass = declared.getDeclaringClass();

                        Set<SootMethod> targets = new HashSet<>();

                        if (declared.isConcrete()) {
                            targets.add(declared);
                        }

                        Collection<SootClass> subs = declClass.isInterface()
                            ? hierarchy.getAllImplementersOfInterface(declClass)
                            : hierarchy.getSubclassesOf(declClass);

                        for (SootClass sub : subs) {
                            if (!sub.isApplicationClass()) continue;
                            
                            SootMethod override = resolveVirtual(sub, declared);
                            if (override != null && override.isConcrete()) {
                                targets.add(override);
                            }
                        }

                        if (!targets.isEmpty()) {
                            chaTargetsCache.put(stmt, targets);
                        }
                    }
                } catch (Exception e) {
                }
            }
        }
    }

    private void buildRTARefinement() {
        for (Map.Entry<Stmt, Set<SootMethod>> entry : chaTargetsCache.entrySet()) {
            Stmt stmt = entry.getKey();
            Set<SootMethod> chaTargets = entry.getValue();
            
            Set<SootMethod> rtaTargets = new HashSet<>();
            for (SootMethod target : chaTargets) {
                SootClass targetClass = target.getDeclaringClass();
                if (instantiatedTypes.contains(targetClass.getType())) {
                    rtaTargets.add(target);
                }
            }
            
            if (!rtaTargets.isEmpty()) {
                chaTargetsCache.put(stmt, rtaTargets);
            }
        }
    }

    private void buildVTARefinement() {
        for (SootClass sc : Scene.v().getApplicationClasses()) {
            if (!sc.isApplicationClass()) continue;

            for (SootMethod method : sc.getMethods()) {
                if (!method.isConcrete()) continue;
                
                try {
                    Body body = method.retrieveActiveBody();
                    Map<Local, Set<Type>> localTypes = computeLocalTypes(body);

                    for (Unit unit : body.getUnits()) {
                        if (!(unit instanceof Stmt)) continue;
                        Stmt stmt = (Stmt) unit;
                        if (!chaTargetsCache.containsKey(stmt)) continue;

                        InvokeExpr invoke = stmt.getInvokeExpr();
                        if (!(invoke instanceof InstanceInvokeExpr)) continue;

                        Value base = ((InstanceInvokeExpr) invoke).getBase();
                        if (!(base instanceof Local)) continue;

                        Local receiver = (Local) base;
                        Set<Type> receiverTypes = localTypes.getOrDefault(receiver, Collections.emptySet());

                        if (receiverTypes.isEmpty()) continue;

                        Set<SootMethod> rtaTargets = chaTargetsCache.get(stmt);
                        Set<SootMethod> vtaTargets = new HashSet<>();
                        
                        for (SootMethod target : rtaTargets) {
                            for (Type receiverType : receiverTypes) {
                                if (receiverType instanceof RefType) {
                                    SootClass receiverClass = ((RefType) receiverType).getSootClass();
                                    SootClass targetClass = target.getDeclaringClass();
                                    if (receiverClass == targetClass ||
                                        receiverClass.getName().equals(targetClass.getName()) ||
                                        isSubclass(receiverClass, targetClass)) {
                                        vtaTargets.add(target);
                                        break;
                                    }
                                }
                            }
                        }

                        if (vtaTargets.size() == 1) {
                            vtaRefinedCache.put(stmt, vtaTargets.iterator().next());
                        }
                    }
                } catch (Exception e) {
                }
            }
        }
    }

    private boolean isSubclass(SootClass child, SootClass parent) {
        SootClass current = child;
        while (current != null) {
            if (current.getName().equals(parent.getName())) {
                return true;
            }
            current = current.hasSuperclass() ? current.getSuperclass() : null;
        }
        return false;
    }

    private Map<Local, Set<Type>> computeLocalTypes(Body body) {
        Map<Local, Set<Type>> result = new HashMap<>();
        
        boolean changed;
        do {
            changed = false;
            for (Unit unit : body.getUnits()) {
                if (!(unit instanceof AssignStmt)) continue;
                AssignStmt assign = (AssignStmt) unit;
                
                Value lhs = assign.getLeftOp();
                Value rhs = assign.getRightOp();
                
                if (!(lhs instanceof Local)) continue;
                Local dest = (Local) lhs;
                
                Set<Type> destTypes = result.get(dest);
                if (destTypes == null) {
                    destTypes = new HashSet<>();
                    result.put(dest, destTypes);
                }
                
                if (rhs instanceof NewExpr) {
                    if (destTypes.add(((NewExpr) rhs).getBaseType())) {
                        changed = true;
                    }
                }
                else if (rhs instanceof Local) {
                    Set<Type> srcTypes = result.get(rhs);
                    if (srcTypes != null) {
                        if (destTypes.addAll(srcTypes)) {
                            changed = true;
                        }
                    }
                }
                else if (rhs instanceof CastExpr) {
                    CastExpr cast = (CastExpr) rhs;
                    Type castType = cast.getCastType();
                    Value castOp = cast.getOp();
                    
                    if (castOp instanceof Local && castType instanceof RefType) {
                        Set<Type> srcTypes = result.get(castOp);
                        if (srcTypes != null) {
                            for (Type type : srcTypes) {
                                if (type instanceof RefType) {
                                    SootClass typeClass = ((RefType) type).getSootClass();
                                    SootClass castClass = ((RefType) castType).getSootClass();
                                    if (isSubclass(typeClass, castClass)) {
                                        if (destTypes.add(type)) {
                                            changed = true;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else if (rhs instanceof InstanceFieldRef) {
                    SootField field = ((InstanceFieldRef) rhs).getField();
                    Set<Type> fieldTypeSet = fieldTypes.get(field);
                    if (fieldTypeSet != null) {
                        if (destTypes.addAll(fieldTypeSet)) {
                            changed = true;
                        }
                    }
                }
            }
        } while (changed);
        
        return result;
    }

    public SootMethod resolveByLocalPointsTo(Body body, Stmt callStmt, InstanceInvokeExpr invoke) {
        Value base = invoke.getBase();
        if (!(base instanceof Local)) return null;

        Local receiver = (Local) base;
        SootMethod declared = invoke.getMethod();
        
        Map<Local, Set<Type>> localTypes = computeLocalTypes(body);
        Set<Type> receiverTypes = localTypes.getOrDefault(receiver, Collections.emptySet());
        
        if (receiverTypes.size() != 1) return null;
        
        Type exactType = receiverTypes.iterator().next();
        if (!(exactType instanceof RefType)) return null;
        
        SootClass exactClass = ((RefType) exactType).getSootClass();
        SootMethod concrete = resolveVirtual(exactClass, declared);
        
        if (concrete != null && concrete.isConcrete()) {
            resolutionSource.put(callStmt, ResolutionTier.LOCAL_PT);
            return concrete;
        }
        
        return null;
    }

    public Set<SootMethod> computeCHATargets(InvokeExpr invoke) {
        FastHierarchy hierarchy = Scene.v().getOrMakeFastHierarchy();
        Set<SootMethod> targets = new HashSet<>();
        
        if (!(invoke instanceof VirtualInvokeExpr) && !(invoke instanceof InterfaceInvokeExpr)) {
            return targets;
        }
        
        SootMethod declared = invoke.getMethod();
        SootClass declClass = declared.getDeclaringClass();
        
        if (declared.isConcrete()) {
            targets.add(declared);
        }
        
        try {
            Collection<SootClass> subs = declClass.isInterface()
                ? hierarchy.getAllImplementersOfInterface(declClass)
                : hierarchy.getSubclassesOf(declClass);
            
            for (SootClass sub : subs) {
                if (!sub.isApplicationClass()) continue;
                SootMethod override = resolveVirtual(sub, declared);
                if (override != null && override.isConcrete()) {
                    targets.add(override);
                }
            }
        } catch (Exception e) {
        }
        
        Set<SootMethod> filteredTargets = new HashSet<>();
        for (SootMethod target : targets) {
            if (instantiatedTypes.contains(target.getDeclaringClass().getType())) {
                filteredTargets.add(target);
            }
        }
        
        return filteredTargets;
    }

    public void addCallSite(Stmt stmt, Set<SootMethod> targets) {
        if (stmt != null && targets != null && !targets.isEmpty()) {
            chaTargetsCache.put(stmt, targets);
            if (targets.size() == 1) {
                vtaRefinedCache.remove(stmt);
            }
        }
    }

    public void removeCallSite(Stmt stmt) {
        chaTargetsCache.remove(stmt);
        vtaRefinedCache.remove(stmt);
        resolutionSource.remove(stmt);
    }

    public SootMethod resolveMonomorphic(Body body, Stmt stmt) {
        if (!stmt.containsInvokeExpr()) return null;
        InvokeExpr invoke = stmt.getInvokeExpr();

        if (!(invoke instanceof VirtualInvokeExpr) &&
            !(invoke instanceof InterfaceInvokeExpr)) return null;

        // Tier 1: CHA+RTA — coarsest, try first
        Set<SootMethod> rtaTargets = chaTargetsCache.getOrDefault(stmt, Collections.emptySet());
        if (rtaTargets.size() == 1) {
            resolutionSource.put(stmt, ResolutionTier.CHA_RTA);
            return rtaTargets.iterator().next();
        }

        // Tier 2: VTA — refines when CHA+RTA left multiple targets
        if (vtaRefinedCache.containsKey(stmt)) {
            resolutionSource.put(stmt, ResolutionTier.VTA);
            return vtaRefinedCache.get(stmt);
        }

        // Tier 3: Local Points-To — most precise, used as final fallback
        if (invoke instanceof InstanceInvokeExpr) {
            SootMethod localPT = resolveByLocalPointsTo(body, stmt, (InstanceInvokeExpr) invoke);
            if (localPT != null) {
                resolutionSource.put(stmt, ResolutionTier.LOCAL_PT);
                return localPT;
            }
        }

        resolutionSource.put(stmt, ResolutionTier.UNRESOLVED);
        return null;
    }

    public SootMethod resolveVirtual(SootClass cls, SootMethod declared) {
        SootClass current = cls;
        while (current != null) {
            SootMethod m = current.getMethodUnsafe(declared.getSubSignature());
            if (m != null && !m.isAbstract()) return m;
            current = current.hasSuperclass() ? current.getSuperclass() : null;
        }
        return null;
    }

    public Set<SootMethod> resolveTargets(Stmt callSite) {
        return chaTargetsCache.getOrDefault(callSite, Collections.emptySet());
    }

    public Map<Stmt, Set<SootMethod>> getMonomorphicSites() {
        Map<Stmt, Set<SootMethod>> mono = new HashMap<>();
        for (Map.Entry<Stmt, Set<SootMethod>> e : chaTargetsCache.entrySet()) {
            if (e.getValue().size() == 1) mono.put(e.getKey(), e.getValue());
        }
        return mono;
    }

    public Set<SootMethod> getAllMethods() {
        Set<SootMethod> methods = new HashSet<>();
        for (SootClass sc : Scene.v().getApplicationClasses())
            methods.addAll(sc.getMethods());
        return methods;
    }

    public ResolutionTier getResolutionTier(Stmt stmt) {
        return resolutionSource.getOrDefault(stmt, ResolutionTier.UNRESOLVED);
    }
}