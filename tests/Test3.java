// Test3: Deep inheritance chain with exact type known at call site
// obj.evaluate(i) - virtual call through abstract class hierarchy
// Single concrete target (LeafNode.evaluate) - should be monomorphic

public class Test3 {
    public static void main(String[] args) {
        long sum = 0;
        for (long i = 0; i < 1000000; i++) {
            LeafNode obj = new LeafNode();   
            sum += obj.evaluate(i); //inlinable - single target
        }
        System.out.println(sum % 1000000007);
    }
}

abstract class Base {
    public abstract long evaluate(long x);
}

class NodeA extends Base {
    public long evaluate(long x) { return x; }
}

class NodeB extends NodeA {
    public long evaluate(long x) { return x * 2; }
}

class LeafNode extends NodeB {
    public long evaluate(long x) { return x * x + x + 1; }
}