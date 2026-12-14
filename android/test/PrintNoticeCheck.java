package net.gordpool.u1widget;

public final class PrintNoticeCheck {
    public static void main(String[] args) {
        assert PrintNotice.active("printing") && PrintNotice.active("paused");
        for(String state : new String[]{"complete","standby","error","cancelled","unknown",null}) {
            assert !PrintNotice.active(state) : state;
        }
        assert PrintNotice.detail(64,97,false).equals("64% · ≈ 1 ч 37 мин");
        assert PrintNotice.detail(64,97,true).equals("64% · Нет связи");
        assert PrintNotice.detail(0,-1,false).equals("0%");
        assert PrintNotice.detail(-1,-1,false).equals("Осталось неизвестно");
    }
}
