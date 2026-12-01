// Tests static, virtual, interface, and constructor wrapper methods 

public class Test1 {
    
    // Wrapper for static method
    public static long m1(long x) {
        return MathUtils.square(x);  // Wrapper calls static method
    }
    
    // Wrapper for virtual method
    public static long m2(long x) {
        Processor p = new FastProcessor();
        return p.process(x);  // Wrapper calls virtual method
    }
    
    // Wrapper for interface method
    public static long m3(long x) {
        Calculator c = new BasicCalculator();
        return c.compute(x);  // Wrapper calls interface method
    }
    
    // Wrapper for constructor + method
    public static long m4(long x) {
        return new Adder().add(x, x);  // Wrapper calls constructor and method
    }
    
    public static void main(String[] args) {
        long sum = 0;
        for (int i = 0; i < 1000000; i++) {
            sum += m1(i);  // Calls wrapper m1
            sum += m2(i);  // Calls wrapper m2
            sum += m3(i);  // Calls wrapper m3
            sum += m4(i);  // Calls wrapper m4
        }
        System.out.println(sum);
    }
}

class MathUtils {
    public static long square(long x) { return x * x; }
}

class Processor {
    public long process(long x) { return x + 1; }
}

class FastProcessor extends Processor {
    public long process(long x) { return x * 2; }
}

interface Calculator {
    long compute(long x);
}

class BasicCalculator implements Calculator {
    public long compute(long x) { return x * (x + 1); }
}

class Adder {
    public long add(long a, long b) { return a + b; }
}