import analysis.CustomCallGraph;
import analysis.HotMethodDetector;
import transform.MethodInliner;
import util.StatsCollector;

import soot.*;
import soot.options.Options;
import java.io.File;
import java.util.*;

public class Main {

    private static String outputDir = "optimized_output";

    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("Usage: java Main [-output-dir <dir>] <ClassName>");
            System.exit(1);
        }

        String className = args[args.length - 1];
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals("-output-dir") && i + 1 < args.length - 1) {
                outputDir = args[++i];
            }
        }

        System.out.println("\n[PA4] ================================================");
        System.out.println("[PA4] Optimizing: " + className);
        System.out.println("[PA4] Output dir: " + outputDir);
        System.out.println("[PA4] ================================================");

        String testDir = findTestDir(className);
        if (testDir == null) {
            System.err.println("[PA4] Cannot find directory containing " + className + ".class");
            System.exit(1);
        }
        System.out.println("[PA4] Test class directory: " + testDir);

        try {
            configureSoot(testDir);
            
            Scene.v().setSootClassPath(Scene.v().getSootClassPath() + File.pathSeparator + testDir);
            
            Scene.v().loadNecessaryClasses();
            promoteTestClasses(testDir);

            System.out.println("[PA4] Application classes: " + Scene.v().getApplicationClasses().size());
            for (SootClass sc : new ArrayList<>(Scene.v().getApplicationClasses())) {
                System.out.println("  - " + sc.getName());
            }

            System.out.println("\n[PA4] Building call graph (CHA + RTA + VTA + LocalPT)...");
            CustomCallGraph callGraph = new CustomCallGraph();
            callGraph.build();

            System.out.println("\n[PA4] Detecting hot methods...");
            HotMethodDetector hotDetector = new HotMethodDetector();
            hotDetector.analyze(new ArrayList<>(Scene.v().getApplicationClasses()));

            System.out.println("\n[PA4] Running method inliner...");
            MethodInliner inliner = new MethodInliner(callGraph, hotDetector);
            inliner.inlineAll(new ArrayList<>(Scene.v().getApplicationClasses()));

            System.out.println("\n[PA4] Writing optimized bytecode to " + outputDir + "...");
            PackManager.v().writeOutput();

            StatsCollector stats = new StatsCollector();
            stats.recordCallGraphStats(callGraph);
            stats.recordHotMethods(hotDetector.getHotMethods().size());
            stats.recordInliningStats(inliner.getStats());
            stats.printSummary();

            System.out.println("\n[INLINE] Total inlined: " + inliner.getSuccessfulInlines());
            System.out.println("[PA4] Done.");
            System.exit(0);

        } catch (Exception e) {
            System.err.println("[PA4] ERROR: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static String findTestDir(String className) {
        String cp = System.getProperty("java.class.path");
        if (cp == null) return null;
        for (String entry : cp.split(File.pathSeparator)) {
            File dir = new File(entry);
            if (dir.isDirectory()) {
                File classFile = new File(dir, className + ".class");
                if (classFile.exists()) {
                    return dir.getAbsolutePath();
                }
                // Also check for inner classes
                File[] files = dir.listFiles(f -> f.getName().startsWith(className + "$"));
                if (files != null && files.length > 0) {
                    return dir.getAbsolutePath();
                }
            }
        }
        return null;
    }

    private static void promoteTestClasses(String testDir) {
        File dir = new File(testDir);
        Set<String> testClassNames = new HashSet<>();
        
        File[] classFiles = dir.listFiles(f -> f.isFile() && f.getName().endsWith(".class"));
        
        if (classFiles != null) {
            for (File f : classFiles) {
                String name = f.getName().replace(".class", "");
                testClassNames.add(name);
                // Also add the base name without inner class suffix
                if (name.contains("$")) {
                    testClassNames.add(name.substring(0, name.indexOf('$')));
                }
            }
        }
        System.out.println("[PA4] Test class names found: " + testClassNames);

        // Promote all test classes and their inner classes to application classes
        for (SootClass sc : new ArrayList<>(Scene.v().getClasses())) {
            String name = sc.getName();
            String simpleName = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : name;
            
            if (testClassNames.contains(simpleName) || testClassNames.contains(name)) {
                sc.setApplicationClass();
                System.out.println("[PA4] Promoting to application: " + name);
            } else {
                // Check if this is an inner class of a test class
                boolean isInnerOfTest = false;
                for (String testName : testClassNames) {
                    if (simpleName.startsWith(testName + "$")) {
                        isInnerOfTest = true;
                        break;
                    }
                }
                if (isInnerOfTest) {
                    sc.setApplicationClass();
                    System.out.println("[PA4] Promoting inner class to application: " + name);
                } else if (sc.isApplicationClass() && !testClassNames.contains(simpleName)) {
                    sc.setLibraryClass();
                }
            }
        }
    }

    private static void configureSoot(String testDir) {
        G.reset();
        Options opts = Options.v();

        opts.set_src_prec(Options.src_prec_class);
        opts.set_output_format(Options.output_format_class);
        opts.set_output_dir(outputDir);
        
        List<String> processDirs = new ArrayList<>();
        processDirs.add(testDir);
        opts.set_process_dir(processDirs);
        
        String cp = System.getProperty("java.class.path");
        opts.set_soot_classpath(cp + File.pathSeparator + testDir);
        opts.set_prepend_classpath(true);
        
        opts.set_whole_program(true);
        opts.set_app(true);
        opts.set_allow_phantom_refs(true);
        opts.set_no_bodies_for_excluded(true);
        opts.set_keep_line_number(true);
        
        List<String> excludes = Arrays.asList(
            "java.", "javax.", "sun.", "sunw.",
            "com.sun.", "jdk.", "org.w3c.", "org.xml.", "junit."
        );
        opts.set_exclude(excludes);
        opts.set_include_all(false);
        
        opts.setPhaseOption("jb", "use-original-names:true");
        opts.setPhaseOption("cg", "verbose:false");
        opts.setPhaseOption("cg", "all-reachable:true");
        
        opts.setPhaseOption("wjop", "enabled:true");
    }
}
