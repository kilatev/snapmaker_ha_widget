package net.gordpool.u1widget;

import java.time.*;
import java.util.*;

final class WasteSchedule {
    static final ZoneId RIGA=ZoneId.of("Europe/Riga");
    static final LocalTime EVENING=LocalTime.of(19,0), CUTOFF=LocalTime.of(22,0);
    static final String GREEN="CSA", YELLOW="MIX";

    static final class Pickup {
        final LocalDate date;
        final String type;
        Pickup(LocalDate date,String type) {
            if(!GREEN.equals(type)&&!YELLOW.equals(type)) throw new IllegalArgumentException("pickup type");
            this.date=date;this.type=type;
        }
    }

    static Pickup next(List<Pickup> dates,String type,LocalDate today) {
        Pickup best=null;
        for(Pickup p:dates) if(p.type.equals(type)&&!p.date.isBefore(today)&&
                (best==null||p.date.isBefore(best.date))) best=p;
        return best;
    }

    static List<Pickup> due(List<Pickup> dates,LocalDate today) {
        List<Pickup> result=new ArrayList<>();
        for(Pickup p:dates) if(p.date.equals(today.plusDays(1))||p.date.equals(today.plusDays(2))) result.add(p);
        result.sort(Comparator.comparing((Pickup p)->p.date).thenComparing(p->p.type));
        return result;
    }

    static ZonedDateTime nextEvening(List<Pickup> dates,Instant now,LocalDate sentDay) {
        ZonedDateTime here=now.atZone(RIGA);
        LocalDate today=here.toLocalDate();
        ZonedDateTime earliest=null;
        for(Pickup p:dates) for(int offset=1;offset<=2;offset++) {
            LocalDate day=p.date.minusDays(offset);
            if(day.isBefore(today)||day.equals(sentDay)) continue;
            ZonedDateTime when=day.atTime(EVENING).atZone(RIGA);
            if(!when.isAfter(here)) {
                if(!day.equals(today)||!here.toLocalTime().isBefore(CUTOFF)) continue;
                when=here.plusSeconds(5);
            }
            if(earliest==null||when.isBefore(earliest)) earliest=when;
        }
        return earliest;
    }

    static String label(String type) { return GREEN.equals(type)?"Зелёный":"Жёлтый"; }
}
