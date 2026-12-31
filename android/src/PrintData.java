package net.gordpool.u1widget;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

final class PrintData {
    static final String LAN = Endpoints.LAN;
    static final String TAILNET = Endpoints.TAILNET;
    final String state, filename;
    final int percent, layer, layers, minutes;
    final Bitmap image;
    final int[] palette;
    final JSONArray spools;
    final long time = System.currentTimeMillis();

    PrintData(String s, String f, int p, int l, int ls, int m, Bitmap b, int[] colors, JSONArray slots) {
        state=s; filename=f; percent=p; layer=l; layers=ls; minutes=m; image=b; palette=colors; spools=slots;
    }

    static byte[] read(String base, String path, int limit) throws IOException {
        if (base.isEmpty()) throw new IOException("Endpoint not configured");
        HttpURLConnection c = (HttpURLConnection) new URL(base+path).openConnection();
        c.setConnectTimeout(base.equals(LAN) ? 900 : 2500); c.setReadTimeout(base.equals(LAN) ? 2200 : 4500); c.setInstanceFollowRedirects(false);
        try {
            if (c.getResponseCode()!=200) throw new IOException("HTTP "+c.getResponseCode());
            try (InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buf=new byte[4096];
                for(int n;(n=in.read(buf))!=-1;) {
                    if(out.size()+n>limit) throw new IOException("Response too large");
                    out.write(buf,0,n);
                }
                return out.toByteArray();
            }
        } finally { c.disconnect(); }
    }

    static JSONObject result(String base, String path) throws Exception {
        return new JSONObject(new String(read(base,path,262144),StandardCharsets.UTF_8)).getJSONObject("result");
    }

    static PrintData load(PrintData old) throws Exception {
        JSONObject status;
        boolean remote;
        try {
            status=result(TAILNET,"/status").getJSONObject("status");
            remote=true;
        } catch (Exception offline) {
            status=result(LAN,"/printer/objects/query?print_stats&virtual_sdcard&display_status&print_task_config=filament_exist,filament_color_rgba").getJSONObject("status");
            remote=false;
        }
        JSONObject stats=status.getJSONObject("print_stats");
        String state=stats.optString("state","unknown"), filename=stats.optString("filename","");
        boolean active=state.equals("printing") || state.equals("paused");
        double fraction=status.optJSONObject("virtual_sdcard")!=null ? status.getJSONObject("virtual_sdcard").optDouble("progress",-1) : -1;
        if(fraction<0 && status.optJSONObject("display_status")!=null) fraction=status.getJSONObject("display_status").optDouble("progress",-1);
        int percent=state.equals("complete") ? 100 : active && fraction>=0 ? (int)Math.round(Math.max(0,Math.min(fraction,1))*100) : -1;
        JSONObject info=stats.optJSONObject("info");
        int layer=info==null ? 0 : info.optInt("current_layer",0), layers=info==null ? 0 : info.optInt("total_layer",0);
        int minutes=remainingMinutes(status,active);
        Bitmap image=null;
        if(!filename.isEmpty() && (active || state.equals("complete") || state.equals("error"))) {
            if(old!=null && filename.equals(old.filename)) image=old.image;
            if(image==null) try { image=remote ? remotePreview(filename) : preview(filename); } catch(Exception ignored) { /* status remains usable */ }
        }
        int[] colors = old!=null && image!=null && image==old.image ? old.palette : palette(image);
        return new PrintData(state,filename,percent,layer,layers,minutes,image,colors,remote ? status.optJSONArray("widget_spools") : localSpools(status));
    }

    static int remainingMinutes(JSONObject status, boolean active) {
        double value=status.optDouble("remaining_minutes",Double.NaN);
        return active && Double.isFinite(value) && value>=0 && value<=10080 ? (int)Math.round(value) : -1;
    }

    private static JSONArray localSpools(JSONObject status) throws JSONException {
        JSONObject cfg=status.optJSONObject("print_task_config");
        JSONArray slots=new JSONArray();
        if(cfg==null) return slots;
        JSONArray loaded=cfg.optJSONArray("filament_exist"), colors=cfg.optJSONArray("filament_color_rgba");
        for(int i=0;i<4;i++) {
            JSONObject slot=new JSONObject();
            if(loaded!=null && loaded.opt(i) instanceof Boolean) slot.put("loaded",loaded.opt(i));
            String rgba=colors==null ? "" : colors.optString(i);
            if(rgba.matches("[0-9a-fA-F]{8}")) slot.put("color",rgba.substring(0,6));
            slots.put(slot);
        }
        return slots;
    }

    private static int[] palette(Bitmap image) {
        if(image==null) return new int[]{ModelPalette.MINT,ModelPalette.MINT_LIGHT};
        Bitmap sample=Bitmap.createScaledBitmap(image,48,48,false);
        int[] pixels=new int[48*48];
        sample.getPixels(pixels,0,48,0,0,48,48);
        if(sample!=image) sample.recycle();
        return ModelPalette.fromPixels(pixels,48,48);
    }

    static Bitmap preview(String filename) throws Exception {
        JSONArray pictures=result(LAN,"/server/files/metadata?filename="+URLEncoder.encode(filename,"UTF-8")).optJSONArray("thumbnails");
        if(pictures==null) return null;
        int best=0; String path=null;
        for(int i=0;i<pictures.length();i++) {
            JSONObject pic=pictures.getJSONObject(i);
            int w=pic.optInt("width"), h=pic.optInt("height");
            if(w>0 && h>0 && w<=512 && h<=512 && w*h>best) { best=w*h; path=pic.optString("relative_path"); }
        }
        if(path==null || path.isEmpty() || path.startsWith("/")) return null;
        int slash=filename.lastIndexOf('/');
        if(slash>=0) path=filename.substring(0,slash+1)+path;
        StringBuilder safe=new StringBuilder("/server/files/gcodes");
        for(String part:path.split("/",-1)) {
            if(part.isEmpty() || part.equals("..") || part.equals(".") || part.contains("\\")) return null;
            safe.append('/').append(URLEncoder.encode(part,"UTF-8").replace("+","%20"));
        }
        return decode(read(LAN,safe.toString(),1048576));
    }

    static Bitmap remotePreview(String key) throws IOException {
        return key.matches("[0-9a-f]{64}") ? decode(read(TAILNET,"/preview/"+key,1048576)) : null;
    }

    private static Bitmap decode(byte[] bytes) {
        BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        if(opts.outWidth<1 || opts.outWidth>512 || opts.outHeight<1 || opts.outHeight>512) return null;
        opts.inJustDecodeBounds=false;
        return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
    }
}
