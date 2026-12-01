// Test7: Interface call - execute() inlines into run(), but run() not inlined into main

public class Test7 {
    public static void main(String[] args) {
        Executor executor = new Executor(new ConcreteStrategy());
        long sum = 0;
        for (int i = 0; i < 1000000; i++) {
            sum += executor.run(i % 1000);
        }
        System.out.println(sum % 1000000007);
    }
}

interface Strategy {
    long execute(long x);
}

class ConcreteStrategy implements Strategy {
    public long execute(long x) {
        return (x * x) % 997;
    }
}

class Executor {
    private Strategy strategy;
    public Executor(Strategy s) { this.strategy = s; }
    public long run(long x) {
        Strategy local = this.strategy;  // Copy field to local
        return local.execute(x);          // Now inlinable!
    }
}