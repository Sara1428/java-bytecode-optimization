// Tests inlining where only one implementation is ever instantiated

public class Test4 {
    public static void main(String[] args) {
        long sum = 0;
        for (int i = 0; i < 1000000; i++) {
            Operation op = new FastOp();      // Only FastOp instantiated (SlowOp never used)
            sum += op.execute(i);             // Interface call - should be monomorphic
        }
        System.out.println(sum % 1000000007);
    }
}

interface Operation {
    long execute(long x);
}

class FastOp implements Operation {
    public long execute(long x) {
        return x * x + x;
    }
}

class SlowOp implements Operation {
    public long execute(long x) {
        return x * x + x;
    }
}