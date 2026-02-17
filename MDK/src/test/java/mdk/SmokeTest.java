package mdk;

public class SmokeTest {
    public static void main(String[] args) throws Exception {
        ExampleMod mod = new ExampleMod();
        mod.onInit(null);
        mod.onTick(null);
        System.out.println("[SmokeTest] OK");
    }
}
