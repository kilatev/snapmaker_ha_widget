package net.gordpool.u1widget;

final class ModelPalette {
    static final int MINT=0xFF62E6BC, MINT_LIGHT=0xFFB5F1E0, PANEL=0xFF142027;

    static int[] fromPixels(int[] pixels,int w,int h) {
        if(w==0 || h==0) return new int[]{MINT,MINT_LIGHT};
        int bg=pixels[0];
        boolean flatBackground=java.util.Arrays.stream(pixels).anyMatch(p->!near(bg,p)) && (bg>>>24)==255 && near(bg,pixels[w-1])
            && near(bg,pixels[w*(h-1)]) && near(bg,pixels[w*h-1]);
        int[] counts=new int[12], rs=new int[12], gs=new int[12], bs=new int[12];
        int total=0, gray=0, graySum=0;
        for(int p:pixels) {
            if((p>>>24)<180 || (flatBackground && near(bg,p))) continue;
            int r=(p>>16)&255, g=(p>>8)&255, b=p&255;
            int max=Math.max(r,Math.max(g,b)), min=Math.min(r,Math.min(g,b)), chroma=max-min;
            if(chroma<24 || chroma<max*.19) { gray++; graySum+=(r+g+b)/3; continue; }
            double hue=max==r ? (g-b)/(double)chroma : max==g ? 2+(b-r)/(double)chroma : 4+(r-g)/(double)chroma;
            int bin=((int)Math.floor(2*hue+.5)+12)%12;
            counts[bin]++; rs[bin]+=r; gs[bin]+=g; bs[bin]+=b; total++;
        }
        if(total<Math.max(4,gray/12)) {
            if(gray<4) return new int[]{MINT,MINT_LIGHT};
            int v=graySum/gray, neutral=readable(rgb(v,v,v));
            return new int[]{neutral,mix(neutral,0xFFEDF4FA,.40)};
        }
        int first=strongest(counts,-1), second=strongest(counts,first);
        int a=accent(first,counts,rs,gs,bs);
        int b=second>=0 && votes(counts,second)>=Math.max(5,total*.16)
            ? accent(second,counts,rs,gs,bs) : mix(a,0xFFEDF4FA,.40);
        return new int[]{a,b};
    }

    private static boolean near(int a,int b) {
        if((b>>>24)<245) return false;
        for(int shift=0;shift<=16;shift+=8)
            if(Math.abs(((a>>shift)&255)-((b>>shift)&255))>11) return false;
        return true;
    }

    private static int votes(int[] n,int i) { return n[i]+n[(i+11)%12]+n[(i+1)%12]; }

    private static int strongest(int[] n,int except) {
        int best=-1;
        for(int i=0;i<12;i++) {
            int diff=Math.abs(i-except);
            if(except>=0 && Math.min(diff,12-diff)<3) continue;
            if(n[i]>0 && (best<0 || votes(n,i)>votes(n,best) || (votes(n,i)==votes(n,best) && n[i]>n[best]))) best=i;
        }
        return best;
    }

    private static int accent(int i,int[] n,int[] r,int[] g,int[] b) {
        int rr=0,gg=0,bb=0;
        for(int k=-1;k<=1;k++) {
            int j=(i+k+12)%12;
            rr+=r[j]; gg+=g[j]; bb+=b[j];
        }
        int count=votes(n,i);
        return readable(mix(rgb(rr/count,gg/count,bb/count),0xFFFFFFFF,.12));
    }

    private static int rgb(int r,int g,int b) { return 0xFF000000|(r<<16)|(g<<8)|b; }
    private static int mix(int a,int b,double t) {
        int color=0xFF000000;
        for(int i=0;i<=16;i+=8)
            color|=(int)Math.round(((a>>i)&255)*(1-t)+((b>>i)&255)*t)<<i;
        return color;
    }
    static double luminance(int c) {
        return .2126*linear(c>>16)+.7152*linear(c>>8)+.0722*linear(c);
    }
    private static double linear(int c) {
        double s=(c&255)/255.;
        return s<=.04045 ? s/12.92 : Math.pow((s+.055)/1.055,2.4);
    }
    private static int readable(int c) {
        for(int i=0;i<=10;i++) {
            int tint=mix(c,0xFFFFFFFF,i/10.);
            if((luminance(tint)+.05)/(luminance(PANEL)+.05)>=4.5) return tint;
        }
        return 0xFFFFFFFF;
    }
}
