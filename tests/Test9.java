// Test9: Array indirection with exact type known (negative test)
// Computable p = arr[0] where arr[0] = new FastWorker()
// However, array access makes type tracking difficult for our analysis

public class Test9 {
    public static void main(String[] args) {
        long sum = 0;
        for (int i = 0; i < 1000000; i++) {
            Computable[] arr = new Computable[1];
            arr[0] = new FastWorker();    
            Computable p = arr[0];        
            sum += p.compute(i);           // [NOT INLINABLE] Array indirection
        }
        System.out.println(sum);
    }
}

interface Computable {
    long compute(long x);
}

class FastWorker implements Computable {
    public long compute(long x) { return x * (x + 1); }
}

class SlowWorker implements Computable {
    public long compute(long x) { return x * (x + 1); }
}