package net.gordpool.u1widget;
import org.json.JSONObject;
public class RemainingCheck {
    public static void main(String[] args) throws Exception {
        JSONObject s=new JSONObject("{\"remaining_minutes\":45.3,\"virtual_sdcard\":{\"progress\":0.15},\"print_stats\":{\"print_duration\":3550}}");
        assert PrintData.remainingMinutes(s,true)==45;
        assert PrintData.remainingMinutes(s,false)==-1;
        s.remove("remaining_minutes");
        assert PrintData.remainingMinutes(s,true)==-1;
        s.put("remaining_minutes","NaN");
        assert PrintData.remainingMinutes(s,true)==-1;
        s.put("remaining_minutes",-1);
        assert PrintData.remainingMinutes(s,true)==-1;
        System.out.println("ETA regression OK");
    }
}
