/*
 * This program is part of the OpenLMIS logistics management information system platform software.
 * Copyright © 2017 VillageReach
 *
 * This program is free software: you can redistribute it and/or modify it under the terms
 * of the GNU Affero General Public License as published by the Free Software Foundation, either
 * version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Affero General Public License for more details. You should have received a copy of
 * the GNU Affero General Public License along with this program. If not, see
 * http://www.gnu.org/licenses.  For additional information contact info@OpenLMIS.org.
 */

package org.openlmis.report.web;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Future;

/**
 * Samples the active connections of one or more pools, summed, while a request runs on another
 * thread.
 */
class PoolSampler {
  private static final long SAMPLE_MILLIS = 50;

  private final List<HikariDataSource> pools;

  PoolSampler(HikariDataSource... pools) {
    this.pools = Arrays.asList(pools);
  }

  int activeConnections() {
    // a pool starts with its first connection request; until then it has no MXBean
    return pools.stream()
        .map(HikariDataSource::getHikariPoolMXBean)
        .filter(Objects::nonNull)
        .mapToInt(HikariPoolMXBean::getActiveConnections)
        .sum();
  }

  List<Integer> sampleUntilDone(Future<?> future) {
    List<Integer> samples = new ArrayList<>();
    while (!future.isDone()) {
      samples.add(activeConnections());
      try {
        Thread.sleep(SAMPLE_MILLIS);
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        break;
      }
    }
    return samples;
  }

  static int max(List<Integer> samples) {
    return samples.stream().mapToInt(Integer::intValue).max().orElse(0);
  }

  /**
   * Run-length form, value x samples, so a whole request fits in one assertion message.
   */
  static String runs(List<Integer> samples) {
    StringBuilder runs = new StringBuilder();
    int start = 0;
    for (int i = 1; i <= samples.size(); i++) {
      if (i == samples.size() || !samples.get(i).equals(samples.get(start))) {
        runs.append(samples.get(start)).append('x').append(i - start).append(' ');
        start = i;
      }
    }
    return runs.toString().trim();
  }
}
