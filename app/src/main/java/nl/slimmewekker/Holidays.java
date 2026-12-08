package nl.slimmewekker;

import java.time.LocalDate;
import java.time.DayOfWeek;

/** Nederlandse feestdagen waarop de meeste mensen vrij zijn. */
final class Holidays {
    private Holidays() {}

    /** Naam van de feestdag op deze datum, of null. */
    static String name(LocalDate d) {
        int y = d.getYear();
        LocalDate easter = easter(y);
        if (d.getMonthValue() == 1 && d.getDayOfMonth() == 1) return "Nieuwjaarsdag";
        if (d.equals(easter)) return "Eerste Paasdag";
        if (d.equals(easter.plusDays(1))) return "Tweede Paasdag";
        LocalDate king = LocalDate.of(y, 4, 27);
        if (king.getDayOfWeek() == DayOfWeek.SUNDAY) king = king.minusDays(1);
        if (d.equals(king)) return "Koningsdag";
        // Bevrijdingsdag is voor de meeste mensen alleen eens in de vijf jaar een vrije dag.
        if (y % 5 == 0 && d.getMonthValue() == 5 && d.getDayOfMonth() == 5) return "Bevrijdingsdag";
        if (d.equals(easter.plusDays(39))) return "Hemelvaartsdag";
        if (d.equals(easter.plusDays(49))) return "Eerste Pinksterdag";
        if (d.equals(easter.plusDays(50))) return "Tweede Pinksterdag";
        if (d.getMonthValue() == 12 && d.getDayOfMonth() == 25) return "Eerste Kerstdag";
        if (d.getMonthValue() == 12 && d.getDayOfMonth() == 26) return "Tweede Kerstdag";
        return null;
    }

    /** Paaszondag (Gregoriaanse kalender, anonieme algoritme). */
    static LocalDate easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4;
        int f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4, k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(y, month, day);
    }
}
