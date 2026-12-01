// Test10: Polymorphic call with multiple possible types (negative test)
// No inlining possible because call site is polymorphic

public class Test10 {
    public static void main(String[] args) {
        long sum = 0;
        for (int i = 1; i <= 1000000; i++) {
            Shape s = new Circle(i);      // Only Circle in this test (but analyzer sees both)
            sum += (long) s.area();       // Virtual call - polymorphic (Circle OR Square)
        }
        System.out.println(sum % 1000000007);
    }
}

abstract class Shape {
    public abstract long area();
}

class Circle extends Shape {
    private long r;
    public Circle(long r) { this.r = r; }
    public long area() { return 3 * r * r; }
}

class Square extends Shape {
    private long side;
    public Square(long s) { this.side = s; }
    public long area() { return side * side; }
}