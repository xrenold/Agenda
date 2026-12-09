package app.pane.agenda.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class QuickParseTest {
    // Sunday 6 December 2026, 11:40.
    private val now = LocalDateTime.of(2026, 12, 6, 11, 40)
    private fun p(s: String) = QuickParse.parse(s, now)

    @Test fun plainTitle() {
        val r = p("buy milk")
        assertEquals("Buy milk", r.title)
        assertNull(r.date)
        assertNull(r.time)
    }

    @Test fun tomorrowAt5pm() {
        val r = p("call bank tomorrow 5pm")
        assertEquals("Call bank", r.title)
        assertEquals(LocalDate.of(2026, 12, 7), r.date)
        assertEquals(LocalTime.of(17, 0), r.time)
    }

    @Test fun atFiveMeansAfternoon() {
        val r = p("pick up parcel at 5")
        assertEquals("Pick up parcel", r.title)
        assertEquals(LocalTime.of(17, 0), r.time)
        assertEquals(LocalDate.of(2026, 12, 6), r.date)
    }

    @Test fun pastTimeMovesToTomorrow() {
        val r = p("stretch 9am")
        assertEquals(LocalDate.of(2026, 12, 7), r.date)
        assertEquals(LocalTime.of(9, 0), r.time)
    }

    @Test fun weekdayAndClock() {
        val r = p("dentist fri at 10:30 for 1h")
        assertEquals("Dentist", r.title)
        assertEquals(LocalDate.of(2026, 12, 11), r.date)
        assertEquals(LocalTime.of(10, 30), r.time)
        assertEquals(60, r.durationMinutes)
        assertTrue(r.looksLikeEvent)
    }

    @Test fun nextWeekday() {
        assertEquals(LocalDate.of(2026, 12, 13), p("plan trip next sunday").date)
        assertEquals(LocalDate.of(2026, 12, 6), p("plan trip sunday").date)
    }

    @Test fun dayMonth() {
        val r = p("renew insurance 12 jan")
        assertEquals("Renew insurance", r.title)
        assertEquals(LocalDate.of(2027, 1, 12), r.date)
        assertEquals(LocalDate.of(2026, 12, 25), p("gifts dec 25th").date)
        assertEquals(LocalDate.of(2026, 12, 20), p("pay fees 20/12").date)
    }

    @Test fun relativeIn() {
        assertEquals(LocalDate.of(2026, 12, 9), p("submit report in 3 days").date)
        val r = p("check oven in 2 hours")
        assertEquals("Check oven", r.title)
        assertEquals(LocalTime.of(13, 40), r.time)
    }

    @Test fun repeats() {
        val rent = p("pay rent every month on 5th")
        assertEquals("Pay rent", rent.title)
        assertEquals(Repeat.MONTHLY, rent.repeat)
        assertEquals(LocalDate.of(2027, 1, 5), rent.date)

        val gym = p("gym every monday 7am")
        assertEquals("Gym", gym.title)
        assertEquals(Repeat.WEEKLY, gym.repeat)
        assertEquals(LocalDate.of(2026, 12, 7), gym.date)
        assertEquals(LocalTime.of(7, 0), gym.time)

        val pills = p("vitamins daily")
        assertEquals(Repeat.DAILY, pills.repeat)
        assertEquals(LocalDate.of(2026, 12, 6), pills.date)
    }

    @Test fun important() {
        val r = p("file taxes ! tomorrow")
        assertTrue(r.important)
        assertEquals("File taxes", r.title)
    }

    @Test fun partsOfDay() {
        val r = p("email ravi tomorrow morning")
        assertEquals("Email ravi", r.title)
        assertEquals(LocalTime.of(9, 0), r.time)
        assertEquals(LocalTime.of(20, 0), p("watch movie tonight").time)
    }

    @Test fun notAnEventWithoutTime() {
        assertFalse(p("meeting notes").looksLikeEvent)
    }

    @Test fun expectations() {
        val r = p("expect ravi to call tomorrow")
        assertTrue(r.isExpect)
        assertEquals("Ravi to call", r.title)
        assertEquals("Ravi", r.who)
        assertEquals(LocalDate.of(2026, 12, 7), r.date)

        val refund = p("waiting on refund from amazon by 15th")
        assertTrue(refund.isExpect)
        assertEquals("Refund from amazon", refund.title)
        assertEquals("Amazon", refund.who)
        assertEquals(LocalDate.of(2026, 12, 15), refund.date)

        assertFalse(p("call ravi tomorrow").isExpect)
    }

    @Test fun repeatIntervalsAndDays() {
        val gym = p("gym every mon and thu 7am")
        assertEquals("Gym", gym.title)
        assertEquals(Repeat.WEEKLY, gym.repeat)
        assertEquals(Repeat.bit(java.time.DayOfWeek.MONDAY) or Repeat.bit(java.time.DayOfWeek.THURSDAY), gym.days)
        assertEquals(LocalDate.of(2026, 12, 7), gym.date)

        val plants = p("water plants every 3 days")
        assertEquals("Water plants", plants.title)
        assertEquals(Repeat.DAILY, plants.repeat)
        assertEquals(3, plants.every)
        assertEquals(LocalDate.of(2026, 12, 6), plants.date)

        val sync = p("team sync every other friday")
        assertEquals("Team sync", sync.title)
        assertEquals(Repeat.WEEKLY, sync.repeat)
        assertEquals(2, sync.every)
        assertEquals(LocalDate.of(2026, 12, 11), sync.date)

        val bill = p("pay bill every 2 months")
        assertEquals(Repeat.MONTHLY, bill.repeat)
        assertEquals(2, bill.every)
    }

    @Test fun nextDates() {
        val monThu = Repeat.bit(java.time.DayOfWeek.MONDAY) or Repeat.bit(java.time.DayOfWeek.THURSDAY)
        val mon = LocalDate.of(2026, 12, 7)
        assertEquals(LocalDate.of(2026, 12, 10), Repeat.WEEKLY.next(mon, 1, monThu))
        assertEquals(LocalDate.of(2026, 12, 14), Repeat.WEEKLY.next(LocalDate.of(2026, 12, 10), 1, monThu))
        assertEquals(LocalDate.of(2026, 12, 21), Repeat.WEEKLY.next(LocalDate.of(2026, 12, 10), 2, monThu))
        assertEquals(LocalDate.of(2026, 12, 21), Repeat.WEEKLY.next(mon, 2))
        assertEquals(LocalDate.of(2026, 12, 10), Repeat.DAILY.next(mon, 3))
        assertEquals("every Mon, Thu", Repeat.describe(Repeat.WEEKLY, 1, monThu, mon))
        assertEquals("every other day", Repeat.describe(Repeat.DAILY, 2, 0, mon))
    }
}
