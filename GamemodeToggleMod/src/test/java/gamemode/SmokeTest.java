package gamemode;

public class SmokeTest {
    public static void main(String[] args) throws Exception {
        GamemodeToggleMod mod = new GamemodeToggleMod();
        mod.onInit(null);
        mod.onTick(null);
        System.out.println("[SmokeTest] OK");
    }
}
