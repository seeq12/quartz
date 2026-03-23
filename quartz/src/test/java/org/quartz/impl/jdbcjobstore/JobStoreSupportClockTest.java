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
package org.quartz.impl.jdbcjobstore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.quartz.AbstractJobStoreTest;
import org.quartz.simpl.CascadingClassLoadHelper;

class JobStoreSupportClockTest {

    @Test
    void lazyDelegateCreationUsesInjectedClock() throws Exception {
        ExposedJobStoreTX store = createStore();
        Clock clock = fixedClock(42_000L);

        store.setClock(clock);
        TrackingDelegate delegate = (TrackingDelegate) store.exposedGetDelegate();

        assertSame(clock, delegate.observedClock);
    }

    @Test
    void setClockUpdatesExistingDelegate() throws Exception {
        ExposedJobStoreTX store = createStore();
        TrackingDelegate delegate = (TrackingDelegate) store.exposedGetDelegate();
        Clock clock = fixedClock(84_000L);

        store.setClock(clock);

        assertSame(clock, delegate.observedClock);
    }

    @Test
    void misfireTimeUsesInjectedClock() throws Exception {
        ExposedJobStoreTX store = createStore();
        store.setMisfireThreshold(500L);
        store.setClock(fixedClock(2_000L));

        assertEquals(1_500L, store.exposedGetMisfireTime());
    }

    private static ExposedJobStoreTX createStore() throws Exception {
        ExposedJobStoreTX store = new ExposedJobStoreTX();
        store.setDataSource("test");
        store.setInstanceId("instance");
        store.setInstanceName("scheduler");
        store.setDriverDelegateClass(TrackingDelegate.class.getName());

        CascadingClassLoadHelper loadHelper = new CascadingClassLoadHelper();
        loadHelper.initialize();
        store.initialize(loadHelper, new AbstractJobStoreTest.SampleSignaler());

        return store;
    }

    private static Clock fixedClock(long epochMilli) {
        return Clock.fixed(Instant.ofEpochMilli(epochMilli), ZoneOffset.UTC);
    }

    static class ExposedJobStoreTX extends JobStoreTX {

        DriverDelegate exposedGetDelegate() throws NoSuchDelegateException {
            return getDelegate();
        }

        long exposedGetMisfireTime() {
            return getMisfireTime();
        }
    }

    public static class TrackingDelegate extends StdJDBCDelegate {
        private Clock observedClock;

        @Override
        public void setClock(Clock clock) {
            super.setClock(clock);
            observedClock = clock;
        }
    }
}
