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

package org.openlmis.report.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;
import net.sf.jasperreports.engine.JRException;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.openlmis.report.CompiledReports;
import org.openlmis.report.exception.JasperReportViewException;
import org.openlmis.report.exception.ReportQueryTimeoutException;
import org.openlmis.report.i18n.JasperMessageKeys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

@SpringBootTest
@DirtiesContext
@ActiveProfiles("test")
@RunWith(SpringRunner.class)
@TestPropertySource(properties = {
    "reports.fill.query-timeout-seconds=2",
    "reports.fill.pool-size=2",
    "spring.datasource.hikari.maximumPoolSize=7",
    "spring.datasource.hikari.maxLifetime=180000",
    "spring.datasource.hikari.idleTimeout=90000"})
public class ReportFillDataSourceIntegrationTest {
  private static final String SHOW_TIMEOUT = "SHOW statement_timeout";
  private static final long POLL_MILLIS = 50;
  private static final String UNDEFINED_OPERATOR = "42883";

  @Autowired
  private JasperReportsViewService service;

  @Autowired
  private MeterRegistry meterRegistry;

  @Autowired
  private HikariDataSource dataSource;

  @Autowired
  @Qualifier("reportFillDataSource")
  private HikariDataSource reportFillDataSource;

  private byte[] sleepTemplate;

  @Before
  public void setUp() throws JRException, IOException {
    sleepTemplate = CompiledReports.compile("/sleep-report.jrxml");
  }

  @Test
  public void fillPoolConnectionsShouldCarryTheStatementTimeout() {
    assertEquals("2s", new JdbcTemplate(reportFillDataSource)
        .queryForObject(SHOW_TIMEOUT, String.class));
  }

  @Test
  public void mainPoolConnectionsShouldHaveNoStatementTimeout() {
    assertEquals("0", new JdbcTemplate(dataSource).queryForObject(SHOW_TIMEOUT, String.class));
  }

  @Test
  public void fillShouldStopAtTheQueryTimeout() {
    long start = System.currentTimeMillis();
    try {
      service.getJasperReportsView(sleepTemplate, params("10"));
      fail("the fill should have been stopped");
    } catch (JasperReportViewException ex) {
      assertTrue("thrown " + ex, ex instanceof ReportQueryTimeoutException);
      assertTrue(ex.getMessage(),
          ex.getMessage().startsWith(JasperMessageKeys.ERROR_JASPER_REPORT_QUERY_TIMEOUT + ":"));
    }
    long elapsed = System.currentTimeMillis() - start;
    assertTrue("stopped after " + elapsed + " ms", elapsed < 5000);
    assertEquals(0, reportFillDataSource.getHikariPoolMXBean().getActiveConnections());
  }

  @Test
  public void fillShouldTakeItsConnectionFromTheFillPool() throws InterruptedException {
    CompletableFuture<byte[]> fill = CompletableFuture.supplyAsync(() -> {
      try {
        return service.getJasperReportsView(sleepTemplate, params("1"));
      } catch (JasperReportViewException ex) {
        throw new IllegalStateException(ex);
      }
    });

    int fillActive = 0;
    int mainActive = 0;
    while (!fill.isDone() && fillActive == 0) {
      fillActive = reportFillDataSource.getHikariPoolMXBean().getActiveConnections();
      mainActive = dataSource.getHikariPoolMXBean().getActiveConnections();
      Thread.sleep(POLL_MILLIS);
    }
    fill.join();

    assertEquals(1, fillActive);
    assertEquals(0, mainActive);
  }

  @Test
  public void fillPoolShouldPublishItsMetrics() throws JasperReportViewException {
    service.getJasperReportsView(sleepTemplate, params("0"));

    Gauge max = meterRegistry.find("hikaricp.connections.max").tag("pool", "report-fill").gauge();
    assertNotNull("no hikaricp.connections.max gauge for pool report-fill", max);
    assertEquals(2.0, max.value(), 0.0);
  }

  @Test
  public void fillPoolShouldTakeTheMainPoolHikariSettingsExceptItsOwn() {
    assertEquals(180000, reportFillDataSource.getMaxLifetime());
    assertEquals(90000, reportFillDataSource.getIdleTimeout());
    assertEquals(2, reportFillDataSource.getMaximumPoolSize());
    assertEquals("report-fill", reportFillDataSource.getPoolName());
    assertEquals(7, dataSource.getMaximumPoolSize());
  }

  @Test
  public void fillPoolShouldBindStringParametersLikeTheMainPool() {
    assertEquals(bindsStringsUntyped(dataSource), bindsStringsUntyped(reportFillDataSource));
  }

  private static boolean bindsStringsUntyped(DataSource pool) {
    try {
      new JdbcTemplate(pool).queryForObject(
          "SELECT CAST('2026-01-01' AS date) = ?", Boolean.class, "2026-01-01");
      return true;
    } catch (DataAccessException ex) {
      // a String bound as varchar: "operator does not exist: date = character varying"
      Throwable cause = ex.getMostSpecificCause();
      if (cause instanceof SQLException
          && UNDEFINED_OPERATOR.equals(((SQLException) cause).getSQLState())) {
        return false;
      }
      throw ex;
    }
  }

  private Map<String, Object> params(String sleepSeconds) {
    Map<String, Object> params = new HashMap<>();
    params.put("format", "pdf");
    params.put("sleepSeconds", sleepSeconds);
    return params;
  }
}
