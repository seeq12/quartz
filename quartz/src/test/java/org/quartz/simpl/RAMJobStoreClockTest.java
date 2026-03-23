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
package org.quartz.simpl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.quartz.AbstractJobStoreTest;
import org.quartz.Job;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;
import org.quartz.JobPersistenceException;
import org.quartz.SimpleTrigger;
import org.quartz.impl.triggers.SimpleTriggerImpl;
import org.quartz.spi.OperableTrigger;
import org.quartz.spi.TriggerFiredResult;

class RAMJobStoreClockTest {

    @Test
    void acquireNextTriggersUsesUpdatedClockAfterTriggerWasStored() throws Exception {
        RAMJobStore store = createStore();
        JobDetail job = storeJob(store, "misfireJob");

        store.setClock(fixedClock(1_000L));
        store.setMisfireThreshold(1L);

        SimpleTriggerImpl trigger = simpleTrigger(job, "misfireTrigger", 1_000L, SimpleTrigger.REPEAT_INDEFINITELY, 1_000L);
        trigger.setMisfireInstruction(SimpleTrigger.MISFIRE_INSTRUCTION_RESCHEDULE_NOW_WITH_EXISTING_REPEAT_COUNT);
        trigger.computeFirstFireTime(null);
        store.storeTrigger(trigger, false);

        store.setClock(fixedClock(5_000L));
        List<OperableTrigger> acquired = store.acquireNextTriggers(5_000L, 1, 0L);

        assertEquals(1, acquired.size());
        assertEquals(date(5_000L), acquired.get(0).getNextFireTime());
        assertEquals(date(5_000L), store.retrieveTrigger(trigger.getKey()).getNextFireTime());
    }

    @Test
    void triggersFiredUsesCurrentClockForBundleFireTime() throws Exception {
        RAMJobStore store = createStore();
        JobDetail job = storeJob(store, "firedJob");

        store.setClock(fixedClock(1_000L));

        SimpleTriggerImpl trigger = simpleTrigger(job, "firedTrigger", 6_000L, 0, 1_000L);
        trigger.computeFirstFireTime(null);
        store.storeTrigger(trigger, false);

        List<OperableTrigger> acquired = store.acquireNextTriggers(6_000L, 1, 0L);
        assertEquals(1, acquired.size());
        store.setClock(fixedClock(7_000L));

        List<TriggerFiredResult> firedResults = store.triggersFired(acquired);

        assertEquals(1, firedResults.size());
        assertEquals(date(7_000L), firedResults.get(0).getTriggerFiredBundle().getFireTime());
    }

    private static RAMJobStore createStore() throws Exception {
        RAMJobStore store = new RAMJobStore();
        CascadingClassLoadHelper loadHelper = new CascadingClassLoadHelper();
        loadHelper.initialize();
        store.initialize(loadHelper, new AbstractJobStoreTest.SampleSignaler());
        store.schedulerStarted();
        return store;
    }

    private static JobDetail storeJob(RAMJobStore store, String name) throws JobPersistenceException {
        JobDetail job = JobBuilder.newJob(EmptyJob.class)
                .withIdentity(name, "group")
                .storeDurably()
                .build();
        store.storeJob(job, false);
        return job;
    }

    private static SimpleTriggerImpl simpleTrigger(JobDetail job, String name, long startTime, int repeatCount, long repeatInterval) {
        SimpleTriggerImpl trigger = new SimpleTriggerImpl();
        trigger.setName(name);
        trigger.setGroup("group");
        trigger.setJobKey(job.getKey());
        trigger.setStartTime(date(startTime));
        trigger.setRepeatCount(repeatCount);
        trigger.setRepeatInterval(repeatInterval);
        return trigger;
    }

    private static Clock fixedClock(long epochMilli) {
        return Clock.fixed(Instant.ofEpochMilli(epochMilli), ZoneOffset.UTC);
    }

    private static Date date(long epochMilli) {
        return new Date(epochMilli);
    }

    public static class EmptyJob implements Job {
        @Override
        public void execute(JobExecutionContext context) {
        }
    }
}
