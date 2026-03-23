/*
 * All content copyright Terracotta, Inc., unless otherwise indicated. All rights reserved.
 * Copyright IBM Corp. 2024, 2025
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy
 * of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations
 * under the License.
 */
package org.quartz.impl.triggers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.TimeZone;

import org.junit.jupiter.api.Test;
import org.quartz.CalendarIntervalTrigger;
import org.quartz.CronTrigger;
import org.quartz.DailyTimeIntervalTrigger;
import org.quartz.SimpleTrigger;
import org.quartz.TimeOfDay;
import org.quartz.DateBuilder.IntervalUnit;
import org.quartz.impl.calendar.BaseCalendar;
import org.quartz.spi.ClockAware;

class TriggerClockTest {

    @Test
    void simpleTriggerGetFireTimeAfterNullUsesInjectedClock() {
        SimpleTriggerImpl trigger = new SimpleTriggerImpl();
        trigger.setStartTime(date(0L));
        trigger.setRepeatInterval(10_000L);
        trigger.setRepeatCount(SimpleTrigger.REPEAT_INDEFINITELY);
        setClock(trigger, fixedClock(35_000L));

        assertEquals(date(40_000L), trigger.getFireTimeAfter(null));
    }

    @Test
    void simpleTriggerImplicitStartTimeUsesInjectedClock() {
        SimpleTriggerImpl trigger = new SimpleTriggerImpl();
        setClock(trigger, fixedClock(35_000L));

        assertEquals(date(35_000L), trigger.getStartTime());
    }

    @Test
    void simpleTriggerImplicitStartTimeStopsFollowingClockAfterFirstFireTimeIsComputed() {
        SimpleTriggerImpl trigger = new SimpleTriggerImpl();
        setClock(trigger, fixedClock(1_000L));

        trigger.computeFirstFireTime(null);
        setClock(trigger, fixedClock(5_000L));

        assertEquals(date(1_000L), trigger.getStartTime());
    }

    @Test
    void simpleTriggerUpdateAfterMisfireUsesInjectedClock() {
        SimpleTriggerImpl trigger = new SimpleTriggerImpl();
        trigger.setStartTime(date(0L));
        trigger.setEndTime(date(100_000L));
        trigger.setRepeatInterval(1_000L);
        trigger.setRepeatCount(5);
        trigger.setMisfireInstruction(SimpleTrigger.MISFIRE_INSTRUCTION_RESCHEDULE_NOW_WITH_EXISTING_REPEAT_COUNT);
        trigger.setNextFireTime(date(1_000L));
        setClock(trigger, fixedClock(35_000L));

        trigger.updateAfterMisfire(null);

        assertEquals(date(35_000L), trigger.getStartTime());
        assertEquals(date(35_000L), trigger.getNextFireTime());
    }

    @Test
    void simpleTriggerUpdateWithNewCalendarUsesInjectedClock() {
        SimpleTriggerImpl trigger = new SimpleTriggerImpl();
        trigger.setStartTime(date(0L));
        trigger.setRepeatInterval(1_000L);
        trigger.setRepeatCount(SimpleTrigger.REPEAT_INDEFINITELY);
        trigger.setPreviousFireTime(date(0L));
        setClock(trigger, fixedClock(3_500L));

        trigger.updateWithNewCalendar(includeFrom(2_500L), 1_000L);

        assertEquals(date(3_000L), trigger.getNextFireTime());
    }

    @Test
    void cronTriggerGetFireTimeAfterNullUsesInjectedClock() throws Exception {
        CronTriggerImpl trigger = new CronTriggerImpl();
        trigger.setStartTime(date("2024-05-20T10:00:00Z"));
        trigger.setTimeZone(TimeZone.getTimeZone("UTC"));
        trigger.setCronExpression("0 * * * * ?");
        setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

        assertEquals(date("2024-05-20T10:16:00Z"), trigger.getFireTimeAfter(null));
    }

    @Test
    void cronTriggerImplicitStartTimeUsesInjectedClock() {
        CronTriggerImpl trigger = new CronTriggerImpl();
        setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

        assertEquals(date("2024-05-20T10:15:30Z"), trigger.getStartTime());
    }

    @Test
    void cronTriggerUpdateAfterMisfireUsesInjectedClock() throws Exception {
        CronTriggerImpl trigger = new CronTriggerImpl();
        trigger.setStartTime(date("2024-05-20T10:00:00Z"));
        trigger.setTimeZone(TimeZone.getTimeZone("UTC"));
        trigger.setCronExpression("0 * * * * ?");
        trigger.setMisfireInstruction(CronTrigger.MISFIRE_INSTRUCTION_DO_NOTHING);
        setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

        trigger.updateAfterMisfire(null);

        assertEquals(date("2024-05-20T10:16:00Z"), trigger.getNextFireTime());
    }

    @Test
    void cronTriggerUpdateWithNewCalendarUsesInjectedClock() throws Exception {
        CronTriggerImpl trigger = new CronTriggerImpl();
        trigger.setStartTime(date("2024-05-20T10:00:00Z"));
        trigger.setTimeZone(TimeZone.getTimeZone("UTC"));
        trigger.setCronExpression("0 * * * * ?");
        trigger.setPreviousFireTime(date("2024-05-20T10:15:00Z"));
        setClock(trigger, fixedClock("2024-05-20T10:18:30Z"));

        trigger.updateWithNewCalendar(includeFrom(date("2024-05-20T10:17:30Z").getTime()), 60_000L);

        assertEquals(date("2024-05-20T10:18:00Z"), trigger.getNextFireTime());
    }

    @Test
    void dailyTimeIntervalTriggerGetFireTimeAfterNullUsesInjectedClock() {
        TimeZone originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            DailyTimeIntervalTriggerImpl trigger = new DailyTimeIntervalTriggerImpl();
            trigger.setStartTime(date("2024-05-20T00:00:00Z"));
            trigger.setStartTimeOfDay(new TimeOfDay(8, 0, 0));
            trigger.setEndTimeOfDay(new TimeOfDay(17, 0, 0));
            trigger.setRepeatIntervalUnit(IntervalUnit.HOUR);
            trigger.setRepeatInterval(1);
            setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

            assertEquals(date("2024-05-20T11:00:00Z"), trigger.getFireTimeAfter(null));
        } finally {
            TimeZone.setDefault(originalTimeZone);
        }
    }

    @Test
    void dailyTimeIntervalTriggerImplicitStartTimeUsesInjectedClock() {
        DailyTimeIntervalTriggerImpl trigger = new DailyTimeIntervalTriggerImpl();
        setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

        assertEquals(date("2024-05-20T10:15:30Z"), trigger.getStartTime());
    }

    @Test
    void dailyTimeIntervalTriggerUpdateAfterMisfireUsesInjectedClock() {
        TimeZone originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            DailyTimeIntervalTriggerImpl trigger = new DailyTimeIntervalTriggerImpl();
            trigger.setStartTime(date("2024-05-20T00:00:00Z"));
            trigger.setStartTimeOfDay(new TimeOfDay(8, 0, 0));
            trigger.setEndTimeOfDay(new TimeOfDay(17, 0, 0));
            trigger.setRepeatIntervalUnit(IntervalUnit.HOUR);
            trigger.setRepeatInterval(1);
            trigger.setMisfireInstruction(DailyTimeIntervalTrigger.MISFIRE_INSTRUCTION_DO_NOTHING);
            setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

            trigger.updateAfterMisfire(null);

            assertEquals(date("2024-05-20T11:00:00Z"), trigger.getNextFireTime());
        } finally {
            TimeZone.setDefault(originalTimeZone);
        }
    }

    @Test
    void dailyTimeIntervalTriggerUpdateWithNewCalendarUsesInjectedClock() {
        TimeZone originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            DailyTimeIntervalTriggerImpl trigger = new DailyTimeIntervalTriggerImpl();
            trigger.setStartTime(date("2024-05-20T00:00:00Z"));
            trigger.setStartTimeOfDay(new TimeOfDay(8, 0, 0));
            trigger.setEndTimeOfDay(new TimeOfDay(17, 0, 0));
            trigger.setRepeatIntervalUnit(IntervalUnit.HOUR);
            trigger.setRepeatInterval(1);
            trigger.setPreviousFireTime(date("2024-05-20T09:00:00Z"));
            setClock(trigger, fixedClock("2024-05-20T12:30:00Z"));

            trigger.updateWithNewCalendar(includeFrom(date("2024-05-20T11:30:00Z").getTime()), 1_000L);

            assertEquals(date("2024-05-20T12:00:00Z"), trigger.getNextFireTime());
        } finally {
            TimeZone.setDefault(originalTimeZone);
        }
    }

    @Test
    void calendarIntervalTriggerGetFireTimeAfterNullUsesInjectedClock() {
        CalendarIntervalTriggerImpl trigger = new CalendarIntervalTriggerImpl();
        trigger.setStartTime(date("2024-05-01T00:00:00Z"));
        trigger.setTimeZone(TimeZone.getTimeZone("UTC"));
        trigger.setRepeatIntervalUnit(IntervalUnit.DAY);
        trigger.setRepeatInterval(1);
        setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

        assertEquals(date("2024-05-21T00:00:00Z"), trigger.getFireTimeAfter(null));
    }

    @Test
    void calendarIntervalTriggerImplicitStartTimeUsesInjectedClock() {
        CalendarIntervalTriggerImpl trigger = new CalendarIntervalTriggerImpl();
        setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

        assertEquals(date("2024-05-20T10:15:30Z"), trigger.getStartTime());
    }

    @Test
    void calendarIntervalTriggerUpdateAfterMisfireUsesInjectedClock() {
        CalendarIntervalTriggerImpl trigger = new CalendarIntervalTriggerImpl();
        trigger.setStartTime(date("2024-05-01T00:00:00Z"));
        trigger.setTimeZone(TimeZone.getTimeZone("UTC"));
        trigger.setRepeatIntervalUnit(IntervalUnit.DAY);
        trigger.setRepeatInterval(1);
        trigger.setMisfireInstruction(CalendarIntervalTrigger.MISFIRE_INSTRUCTION_DO_NOTHING);
        setClock(trigger, fixedClock("2024-05-20T10:15:30Z"));

        trigger.updateAfterMisfire(null);

        assertEquals(date("2024-05-21T00:00:00Z"), trigger.getNextFireTime());
    }

    @Test
    void calendarIntervalTriggerUpdateWithNewCalendarUsesInjectedClock() {
        CalendarIntervalTriggerImpl trigger = new CalendarIntervalTriggerImpl();
        trigger.setStartTime(date("2024-05-01T00:00:00Z"));
        trigger.setTimeZone(TimeZone.getTimeZone("UTC"));
        trigger.setRepeatIntervalUnit(IntervalUnit.DAY);
        trigger.setRepeatInterval(1);
        trigger.setPreviousFireTime(date("2024-05-19T00:00:00Z"));
        setClock(trigger, fixedClock("2024-05-21T12:00:00Z"));

        trigger.updateWithNewCalendar(includeFrom(date("2024-05-20T12:00:00Z").getTime()), 3_600_000L);

        assertEquals(date("2024-05-22T00:00:00Z"), trigger.getNextFireTime());
    }

    private static BaseCalendar includeFrom(long cutoff) {
        return new BaseCalendar() {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isTimeIncluded(long timeStamp) {
                return timeStamp >= cutoff;
            }

            @Override
            public long getNextIncludedTime(long timeStamp) {
                return Math.max(timeStamp, cutoff);
            }
        };
    }

    private static Clock fixedClock(long epochMilli) {
        return Clock.fixed(Instant.ofEpochMilli(epochMilli), ZoneOffset.UTC);
    }

    private static Clock fixedClock(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
    }

    private static Date date(long epochMilli) {
        return new Date(epochMilli);
    }

    private static Date date(String instant) {
        return Date.from(Instant.parse(instant));
    }

    private static void setClock(AbstractTrigger<?> trigger, Clock clock) {
        ((ClockAware) trigger).setClock(clock);
    }
}
