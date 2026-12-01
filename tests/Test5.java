// Tests inlining of multiple methods on same object (addValue + getValue)

public class Test5 {
    public static void main(String[] args) {
        long total = 0;
        for (int i = 0; i < 1000000; i++) {
            Accumulator acc = new Accumulator();  // New object each iteration
            acc.addValue(i);                     // Virtual call - should inline
            total += acc.getValue();             // Virtual call - should inline
        }
        System.out.println(total);
    }
}

class Accumulator {
    long val = 0;
    public void addValue(long x) { val += x; }   
    public long getValue() { return val; }       
}