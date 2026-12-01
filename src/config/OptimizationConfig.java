package config;

public class OptimizationConfig {
    
    // Inlining limits
    public static final int MAX_INLINE_SIZE = 50;     
    public static final int MAX_INLINE_DEPTH = 5;      
    
    // Inlining policies
    public static final boolean INLINE_WITH_EXCEPTIONS = false;  
    public static final boolean INLINE_COLD_METHODS = true;     
    
    public static final boolean VERBOSE = false;    
    
    // Analysis precision
    public static final boolean ENABLE_VTA = true;     
    public static final boolean ENABLE_LOCAL_PT = true; 

    public static final boolean ENABLE_CHA = true;
    public static final boolean ENABLE_RTA = true;
    
    private OptimizationConfig() {}
}