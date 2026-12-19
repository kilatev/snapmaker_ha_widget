package net.gordpool.u1widget;
import java.time.*;
import java.util.*;

public final class WasteScheduleCheck {
    public static void main(String[] args) {
        LocalDate march=LocalDate.parse("2027-03-29");
        LocalDate jan=LocalDate.parse("2027-01-01");
        List<WasteSchedule.Pickup> pickups=Arrays.asList(
            new WasteSchedule.Pickup(march,WasteSchedule.GREEN),new WasteSchedule.Pickup(jan,WasteSchedule.YELLOW));
        ZonedDateTime evening=WasteSchedule.nextEvening(pickups,Instant.parse("2026-12-30T10:00:00Z"),null);
        assert evening.toInstant().equals(Instant.parse("2026-12-30T17:00:00Z"));
        assert WasteSchedule.due(pickups,jan.minusDays(1)).get(0).type.equals(WasteSchedule.YELLOW);
        assert WasteSchedule.due(pickups,jan).isEmpty();
        assert WasteSchedule.next(pickups,WasteSchedule.YELLOW,jan.plusDays(1))==null;
        ZonedDateTime spring=WasteSchedule.nextEvening(pickups,Instant.parse("2027-03-27T18:00:00Z"),march.minusDays(2));
        assert spring.toInstant().equals(Instant.parse("2027-03-28T16:00:00Z"));
        ZonedDateTime catchup=WasteSchedule.nextEvening(pickups,Instant.parse("2027-03-28T17:15:00Z"),null);
        assert catchup.toInstant().equals(Instant.parse("2027-03-28T17:15:05Z"));
        assert WasteSchedule.nextEvening(pickups,Instant.parse("2027-03-28T19:00:00Z"),null)==null;
        System.out.println("Waste reminder dates, Riga DST, catch-up and cutoff OK");
    }
}
