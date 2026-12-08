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

package org.openlmis.report;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.HealthContributor;
import org.springframework.boot.actuate.jdbc.DataSourceHealthIndicator;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

/**
 * Report fills get a pool of their own, so slow reports can't take the connections the rest of
 * the service needs. Its connections carry a statement timeout; the main pool's don't.
 */
@Configuration
public class DataSourceConfiguration {
  private static final String HIKARI_PREFIX = "spring.datasource.hikari";

  /**
   * The service's main pool, built as Spring Boot's auto-configuration builds it.
   */
  @Bean
  @Primary
  @ConfigurationProperties(prefix = HIKARI_PREFIX)
  public HikariDataSource dataSource(DataSourceProperties properties) {
    return properties.initializeDataSourceBuilder().type(HikariDataSource.class).build();
  }

  /**
   * The pool report fills take their connections from. Built from the same datasource and Hikari
   * properties as the main pool, so parameters bind the same way and connections are recycled on
   * the same schedule; only the name, the size and the statement timeout are its own.
   */
  @Bean
  public HikariDataSource reportFillDataSource(DataSourceProperties properties,
      Environment environment,
      @Value("${reports.fill.pool-size}") int poolSize,
      @Value("${reports.fill.query-timeout-seconds}") int queryTimeoutSeconds) {
    HikariDataSource dataSource = properties.initializeDataSourceBuilder()
        .type(HikariDataSource.class).build();
    Binder.get(environment).bind(HIKARI_PREFIX, Bindable.ofInstance(dataSource));
    dataSource.setPoolName("report-fill");
    dataSource.setMaximumPoolSize(poolSize);
    dataSource.setConnectionInitSql("SET statement_timeout = '" + queryTimeoutSeconds + "s'");
    return dataSource;
  }

  /**
   * Checks the main pool only. Boot's default would check every DataSource, and a health check
   * waiting on a report-fill pool that slow reports have filled would fail, taking the whole
   * service out of the routing.
   */
  @Bean
  public HealthContributor dbHealthContributor(HikariDataSource dataSource) {
    return new DataSourceHealthIndicator(dataSource);
  }
}
