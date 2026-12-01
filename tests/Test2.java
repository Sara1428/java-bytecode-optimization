// inlining of interface method where receiver type is exactly Doubler

public class Test2 {
    public static void main(String[] args) {
        long result = 0;
        for (int i = 0; i < 1000000; i++) {
            Transformer t = new Doubler(); 
            result += t.transform(i);       // Interface call - should become direct
        }
        System.out.println(result);
    }
}

interface Transformer {
    long transform(long x);
}

class Doubler implements Transformer {
    public long transform(long x) {
        return x * (x + 1);
    }
}