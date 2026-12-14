package net.gordpool.u1widget;
import java.util.Arrays;

public final class ModelPaletteCheck {
    private static final int BLUE=0xFF17106D, ORANGE=0xFFF9720E, RED=0xFFCF0428, WHITE=0xFFFFFFFF;
    private static int r(int c) { return (c>>16)&255; }
    private static int b(int c) { return c&255; }
    private static void contrast(int[] pair) {
        for(int c:pair) assert (ModelPalette.luminance(c)+.05)/(ModelPalette.luminance(ModelPalette.PANEL)+.05)>=4.5;
    }
    public static void main(String[] args) {
        int[] p=new int[100]; Arrays.fill(p,0x0013FE46);
        assert ModelPalette.fromPixels(p,10,10)[0]==ModelPalette.MINT;
        Arrays.fill(p,WHITE);
        Arrays.fill(p,20,60,BLUE);
        Arrays.fill(p,60,85,ORANGE);
        int[] pair=ModelPalette.fromPixels(p,10,10);
        assert b(pair[0])>r(pair[0]) && r(pair[1])>b(pair[1]); contrast(pair);
        Arrays.fill(p,60,85,0x0000FF00);
        pair=ModelPalette.fromPixels(p,10,10);
        assert b(pair[0])>r(pair[0]) && b(pair[1])>r(pair[1]) && pair[0]!=pair[1]; contrast(pair);
        Arrays.fill(p,20,60,0xFF222222);
        pair=ModelPalette.fromPixels(p,10,10);
        assert r(pair[0])==b(pair[0]) && pair[0]!=ModelPalette.MINT; contrast(pair);
        Arrays.fill(p,RED);
        pair=ModelPalette.fromPixels(p,10,10);
        assert r(pair[0])>b(pair[0]) && r(pair[1])>b(pair[1]); contrast(pair);
        System.out.println("Model palette: transparent, two-color, one-color, neutral and contrast checks passed");
    }
}
