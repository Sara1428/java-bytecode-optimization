package util;

import analysis.CustomCallGraph;
import soot.SootMethod;
import soot.jimple.Stmt;
import java.util.Map;
import java.util.Set;

public class StatsCollector {

    private int monomorphicSites = 0;
    private int hotMethodCount   = 0;
    private int inlinedSites     = 0;
    private int vtaResolved      = 0;
    private int localPTResolved  = 0;
    private int chaRTAResolved   = 0;

    public void recordCallGraphStats(CustomCallGraph callGraph) {
        Map<Stmt, Set<SootMethod>> monomorphic = callGraph.getMonomorphicSites();
        this.monomorphicSites = monomorphic.size();
    }

    public void recordHotMethods(int count) {
        this.hotMethodCount = count;
    }

    public void recordInliningStats(Map<String, Integer> stats) {
        this.inlinedSites    = stats.getOrDefault("successful", 0);
        this.vtaResolved     = stats.getOrDefault("byVTA",      0);
        this.localPTResolved = stats.getOrDefault("byLocalPT",  0);
        this.chaRTAResolved  = stats.getOrDefault("byCHARTA",   0);
    }

    public void printSummary() {
        System.out.println("\n" + repeat("=", 52));
        System.out.println("  OPTIMIZATION SUMMARY");
        System.out.println(repeat("=", 52));
        System.out.printf("  %-35s %d%n", "Monomorphic call sites (CHA+RTA):", monomorphicSites);
        System.out.printf("  %-35s %d%n", "Hot methods detected:",             hotMethodCount);
        System.out.println(repeat("-", 52));
        System.out.printf("  %-35s %d%n", "Total sites inlined:",       inlinedSites);
        System.out.printf("  %-35s %d%n", "  Resolved by CHA+RTA:",     chaRTAResolved);
        System.out.printf("  %-35s %d%n", "  Resolved by VTA:",          vtaResolved);
        System.out.printf("  %-35s %d%n", "  Resolved by local PT:",     localPTResolved);
        System.out.println(repeat("-", 52));
        System.out.println("  Analysis tiers used:");
        System.out.println("    Tier 1: CHA + RTA instantiation filter");
        System.out.println("    Tier 2: VTA (intraprocedural assignment flow)");
        System.out.println("    Tier 3: Local points-to (backward walk to NewExpr)");
        System.out.println("  Soundness: conservative — skip when ambiguous");
        System.out.println(repeat("=", 52));
    }

    private String repeat(String s, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) sb.append(s);
        return sb.toString();
    }
}