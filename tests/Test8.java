// Test8: Polymorphic call with multiple possible types (negative test)
// Worker can be PlusOne OR TimesTwo - receiver type is ambiguous at runtime
// No inlining possible because call site is truly polymorphic

public class Test8 {
    public static void main(String[] args) {
        long total = 0;
        for (int i = 0; i < 1000000; i++) {
            Worker op;
            if (i % 2 == 0) {
                op = new PlusOne();  
            } else {
                op = new TimesTwo();  
            }
            total += op.work(i);      // [NOT INLINABLE] Two possible targets
        }
        System.out.println(total);
    }
}

interface Worker {
    long work(long x);
}

class PlusOne implements Worker {
    public long work(long x) { return x + 1; }
}

class TimesTwo implements Worker {
    public long work(long x) { return x * 2; }
}