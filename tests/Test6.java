// Test6: Cascading wrapper call inlining (wrapper delegates to inner processor)
// Note: inner.process() is called on a field reference (this.inner)

public class Test6 {
    public static void main(String[] args) {
        long sum = 0;
        Wrapper wrapper = new Wrapper(new Processor6());
        for (int i = 0; i < 1000000; i++) {
            sum += wrapper.compute(i);  // Wrapper call - delegates to inner.process()
        }
        System.out.println(sum);
    }
}

class Processor6 {
    public long process(long x) {
        return x * (x + 1);  // Leaf method - actual computation
    }
}

class Wrapper {
    private Processor6 inner;
    public Wrapper(Processor6 p) { this.inner = p; }
    public long compute(long x) {
        return inner.process(x); //Field reference receiver (this.inner)
    }
}