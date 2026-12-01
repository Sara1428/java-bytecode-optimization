package analysis;

import soot.*;
import soot.jimple.*;
import soot.toolkits.graph.*;
import java.util.*;

public class HotMethodDetector {

    private final Set<SootMethod> hotMethods = new HashSet<>();
    private final Set<SootMethod> processing = new HashSet<>();

    public void analyze(Collection<SootClass> classes) {
        List<SootClass> classList = new ArrayList<>(classes);

        for (SootClass sc : classList) {
            for (SootMethod method : new ArrayList<>(sc.getMethods())) {
                if (method.isConcrete()) {
                    try {
                        if (containsLoop(method)) {
                            hotMethods.add(method);
                        }
                    } catch (Exception e) {
                    }
                }
            }
        }

        propagateHotness();
    }

    private boolean containsLoop(SootMethod method) {
        Body body = method.retrieveActiveBody();
        UnitGraph graph = new BriefUnitGraph(body);
        
        Set<Unit> visited = new HashSet<>();
        Set<Unit> recursionStack = new HashSet<>();
        
        for (Unit start : graph.getHeads()) {
            if (hasCycleDFS(start, graph, visited, recursionStack)) {
                return true;
            }
        }
        return false;
    }
    
    private boolean hasCycleDFS(Unit unit, UnitGraph graph, 
                                 Set<Unit> visited, Set<Unit> recursionStack) {
        if (recursionStack.contains(unit)) return true;
        if (visited.contains(unit)) return false;
        
        visited.add(unit);
        recursionStack.add(unit);
        
        for (Unit succ : graph.getSuccsOf(unit)) {
            if (hasCycleDFS(succ, graph, visited, recursionStack)) {
                return true;
            }
        }
        
        recursionStack.remove(unit);
        return false;
    }

    private void propagateHotness() {
        Queue<SootMethod> worklist = new LinkedList<>(hotMethods);
        processing.clear();
        
        while (!worklist.isEmpty()) {
            SootMethod caller = worklist.poll();
            
            if (processing.contains(caller)) continue;
            processing.add(caller);
            
            try {
                if (!caller.isConcrete()) continue;
                
                Body body = caller.retrieveActiveBody();
                
                for (Unit unit : body.getUnits()) {
                    if (!(unit instanceof Stmt)) continue;
                    Stmt stmt = (Stmt) unit;
                    if (!stmt.containsInvokeExpr()) continue;
                    
                    InvokeExpr invoke = stmt.getInvokeExpr();
                    
                    Set<SootMethod> targets = resolveTargets(invoke);
                    
                    for (SootMethod target : targets) {
                        if (target != null && target.isConcrete() && !hotMethods.contains(target)) {
                            hotMethods.add(target);
                            worklist.add(target);
                        }
                    }
                }
            } catch (Exception e) {
            } finally {
                processing.remove(caller);
            }
        }
    }
    
    private Set<SootMethod> resolveTargets(InvokeExpr invoke) {
        Set<SootMethod> targets = new HashSet<>();
        
        if (invoke instanceof StaticInvokeExpr) {
            SootMethod target = invoke.getMethod();
            if (target.isConcrete()) {
                targets.add(target);
            }
        } 
        else if (invoke instanceof SpecialInvokeExpr) {
            SootMethod target = invoke.getMethod();
            if (target.isConcrete()) {
                targets.add(target);
            }
        }
        else if (invoke instanceof VirtualInvokeExpr || invoke instanceof InterfaceInvokeExpr) {
            SootMethod declared = invoke.getMethod();
            if (declared.isConcrete()) {
                targets.add(declared);
            }
        }
        
        return targets;
    }

    public boolean isHotMethod(SootMethod method) {
        return hotMethods.contains(method);
    }

    public Set<SootMethod> getHotMethods() {
        return Collections.unmodifiableSet(hotMethods);
    }
}