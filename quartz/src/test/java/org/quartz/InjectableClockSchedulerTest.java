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
package org.quartz;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.TimeZone;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.quartz.core.QuartzScheduler;
import org.quartz.core.QuartzSchedulerResources;
import org.quartz.impl.StdScheduler;
import org.quartz.impl.StdSchedulerFactory;

class InjectableClockSchedulerTest {

    @Test
    void schedulerRunningSinceUsesInjectedClock() throws Exception {
        Scheduler scheduler = createScheduler("ClockRunningSinceScheduler");
        Clock clock = fixedClock("2024-05-20T10:15:30Z");
        injectClock(scheduler, clock);

        try {
            scheduler.start();

            assertEquals(Date.from(clock.instant()), scheduler.getMetaData().getRunningSince());
        } finally {
            scheduler.shutdown(true);
        }
    }

    @Test
    void triggerJobUsesInjectedClockForImmediateTriggerStartTime() throws Exception {
        Scheduler scheduler = createScheduler("ClockTriggerJobScheduler");
        Clock clock = fixedClock("2024-05-20T10:15:30Z");
        injectClock(scheduler, clock);

        try {
            JobDetail job = JobBuilder.newJob(EmptyJob.class)
                    .withIdentity("job", "group")
                    .storeDurably()
                    .build();
            scheduler.addJob(job, false);

            scheduler.triggerJob(job.getKey());

            List<? extends Trigger> triggers = scheduler.getTriggersOfJob(job.getKey());
            assertEquals(1, triggers.size());

            Trigger trigger = triggers.get(0);
            Date now = Date.from(clock.instant());
            assertTrue(trigger.getKey().getName().startsWith("MT_"));
            assertEquals(now, trigger.getStartTime());
            assertEquals(now, trigger.getNextFireTime());
        } finally {
            scheduler.shutdown(true);
        }
    }

    @Test
    void triggerBuilderStartNowUsesInjectedClockWhenScheduled() throws Exception {
        Scheduler scheduler = createScheduler("ClockStartNowScheduler");
        Clock clock = fixedClock("2024-05-20T10:15:30Z");
        injectClock(scheduler, clock);

        try {
            JobDetail job = JobBuilder.newJob(EmptyJob.class)
                    .withIdentity("job", "group")
                    .build();

            Trigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity("trigger", "group")
                    .forJob(job)
                    .startNow()
                    .build();

            Date fireTime = scheduler.scheduleJob(job, trigger);
            Trigger scheduledTrigger = scheduler.getTrigger(trigger.getKey());
            Date now = Date.from(clock.instant());

            assertEquals(now, fireTime);
            assertEquals(now, scheduledTrigger.getStartTime());
            assertEquals(now, scheduledTrigger.getNextFireTime());
        } finally {
            scheduler.shutdown(true);
        }
    }

    @Test
    void cronTriggerWithoutExplicitStartUsesInjectedClockWhenScheduled() throws Exception {
        Scheduler scheduler = createScheduler("ClockCronTriggerScheduler");
        Clock clock = fixedClock("2024-05-20T10:15:30Z");
        injectClock(scheduler, clock);

        try {
            JobDetail job = JobBuilder.newJob(EmptyJob.class)
                    .withIdentity("job", "group")
                    .build();

            Trigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity("trigger", "group")
                    .forJob(job)
                    .withSchedule(CronScheduleBuilder.cronSchedule("0 * * * * ?")
                            .inTimeZone(TimeZone.getTimeZone("UTC")))
                    .build();

            Date fireTime = scheduler.scheduleJob(job, trigger);
            Trigger scheduledTrigger = scheduler.getTrigger(trigger.getKey());

            assertEquals(Date.from(clock.instant()), scheduledTrigger.getStartTime());
            assertEquals(date("2024-05-20T10:16:00Z"), fireTime);
            assertEquals(date("2024-05-20T10:16:00Z"), scheduledTrigger.getNextFireTime());
        } finally {
            scheduler.shutdown(true);
        }
    }

    @Test
    void schedulerWakesWhenInjectedClockAdvances() throws Exception {
        Scheduler scheduler = createScheduler("ClockAdvanceScheduler");
        MutableClock clock = mutableClock("2024-05-20T10:15:30Z");
        injectClock(scheduler, clock);

        try {
            CountDownLatch latch = new CountDownLatch(1);
            scheduler.getContext().put("latch", latch);

            JobDetail job = JobBuilder.newJob(LatchingJob.class)
                    .withIdentity("job", "group")
                    .build();

            Trigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity("trigger", "group")
                    .forJob(job)
                    .withSchedule(CronScheduleBuilder.cronSchedule("35 15 10 * * ?")
                            .inTimeZone(TimeZone.getTimeZone("UTC")))
                    .build();

            scheduler.scheduleJob(job, trigger);
            scheduler.start();

            assertFalse(latch.await(50, TimeUnit.MILLISECONDS));

            clock.advance(Duration.ofSeconds(5));

            assertTrue(latch.await(1, TimeUnit.SECONDS));
        } finally {
            scheduler.shutdown(true);
        }
    }

    @Test
    void repeatingSimpleTriggerUsesInjectedClockForSubsequentFirings() throws Exception {
        Scheduler scheduler = createScheduler("ClockSimpleTriggerScheduler");
        MutableClock clock = mutableClock("2024-05-20T10:15:30Z");
        injectClock(scheduler, clock);

        try {
            AtomicInteger executionCount = new AtomicInteger();
            scheduler.getContext().put("executionCount", executionCount);

            JobDetail job = JobBuilder.newJob(CountingJob.class)
                    .withIdentity("job", "group")
                    .build();

            Trigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity("trigger", "group")
                    .forJob(job)
                    .startNow()
                    .withSchedule(SimpleScheduleBuilder.simpleSchedule()
                            .withIntervalInSeconds(5)
                            .repeatForever())
                    .build();

            scheduler.scheduleJob(job, trigger);
            scheduler.start();

            awaitExecutionCount(executionCount, 1);
            TimeUnit.MILLISECONDS.sleep(100);
            assertEquals(1, executionCount.get());

            clock.advance(Duration.ofSeconds(5));

            awaitExecutionCount(executionCount, 2);
        } finally {
            scheduler.shutdown(true);
        }
    }

    private static Scheduler createScheduler(String schedulerName) throws SchedulerException {
        Properties properties = new Properties();
        properties.setProperty(StdSchedulerFactory.PROP_SCHED_INSTANCE_NAME, schedulerName);
        properties.setProperty(StdSchedulerFactory.PROP_THREAD_POOL_PREFIX + ".threadCount", "1");
        return new StdSchedulerFactory(properties).getScheduler();
    }

    private static Clock fixedClock(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
    }

    private static MutableClock mutableClock(String instant) {
        return new MutableClock(Instant.parse(instant), ZoneOffset.UTC);
    }

    private static Date date(String instant) {
        return Date.from(Instant.parse(instant));
    }

    private static void injectClock(Scheduler scheduler, Clock clock) throws Exception {
        extractResources(scheduler).setClock(clock);
    }

    private static QuartzSchedulerResources extractResources(Scheduler scheduler) throws Exception {
        Field sched = StdScheduler.class.getDeclaredField("sched");
        sched.setAccessible(true);

        QuartzScheduler quartzScheduler = (QuartzScheduler) sched.get(scheduler);

        Field resources = QuartzScheduler.class.getDeclaredField("resources");
        resources.setAccessible(true);

        return (QuartzSchedulerResources) resources.get(quartzScheduler);
    }

    public static class EmptyJob implements Job {
        @Override
        public void execute(JobExecutionContext context) {
        }
    }

    public static class LatchingJob implements Job {
        @Override
        public void execute(JobExecutionContext context) throws JobExecutionException {
            try {
                CountDownLatch latch = (CountDownLatch) context.getScheduler().getContext().get("latch");
                latch.countDown();
            } catch (SchedulerException e) {
                throw new JobExecutionException(e);
            }
        }
    }

    public static class CountingJob implements Job {
        @Override
        public void execute(JobExecutionContext context) throws JobExecutionException {
            try {
                AtomicInteger executionCount =
                        (AtomicInteger) context.getScheduler().getContext().get("executionCount");
                executionCount.incrementAndGet();
            } catch (SchedulerException e) {
                throw new JobExecutionException(e);
            }
        }
    }

    private static final class MutableClock extends Clock {
        private final ZoneId zone;
        private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
        private volatile Instant instant;

        private MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }

        public void addClockChangeListener(Runnable listener) {
            listeners.add(listener);
        }

        public void removeClockChangeListener(Runnable listener) {
            listeners.remove(listener);
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
            for (Runnable listener : listeners) {
                listener.run();
            }
        }
    }

    private static void awaitExecutionCount(AtomicInteger executionCount, int expectedCount)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        while (executionCount.get() < expectedCount && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(10);
        }

        assertEquals(expectedCount, executionCount.get());
    }
}
