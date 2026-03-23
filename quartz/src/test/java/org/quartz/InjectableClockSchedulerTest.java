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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Properties;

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

    private static Scheduler createScheduler(String schedulerName) throws SchedulerException {
        Properties properties = new Properties();
        properties.setProperty(StdSchedulerFactory.PROP_SCHED_INSTANCE_NAME, schedulerName);
        properties.setProperty(StdSchedulerFactory.PROP_THREAD_POOL_PREFIX + ".threadCount", "1");
        return new StdSchedulerFactory(properties).getScheduler();
    }

    private static Clock fixedClock(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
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
}
