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

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.assertTrue;

import com.zaxxer.hikari.HikariDataSource;
import guru.nidi.ramltester.junit.RamlMatchers;
import io.restassured.RestAssured;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.sf.jasperreports.engine.JRException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.openlmis.report.CompiledReports;
import org.openlmis.report.domain.JasperTemplate;
import org.openlmis.report.domain.JasperTemplateParameter;
import org.openlmis.report.domain.ReportCategory;
import org.openlmis.report.i18n.JasperMessageKeys;
import org.openlmis.report.repository.JasperTemplateRepository;
import org.openlmis.report.repository.ReportCategoryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = {
    "reports.fill.query-timeout-seconds=5",
    "reports.fill.pool-size=2"})
public class ReportConnectionUsageIntegrationTest extends BaseWebIntegrationTest {
  private static final String TEMPLATE_URL = "/api/reports/templates/common/{id}";
  private static final String REPORT_URL = TEMPLATE_URL + "/pdf";
  private static final String GENERATE_URL = "/api/reports/generate";
  private static final String HEALTH_URL = "/actuator/health";

  @Autowired
  private HikariDataSource dataSource;

  @Autowired
  @Qualifier("reportFillDataSource")
  private HikariDataSource reportFillDataSource;

  @Autowired
  private JasperTemplateRepository jasperTemplateRepository;

  @Autowired
  private ReportCategoryRepository reportCategoryRepository;

  @LocalServerPort
  private int port;

  private PoolSampler pool;

  private ReportCategory category;
  private JasperTemplate template;

  @Before
  public void setUp() throws JRException, IOException {
    mockUserAuthenticated();
    pool = new PoolSampler(dataSource, reportFillDataSource);

    category = new ReportCategory();
    category.setName("connection-usage-" + UUID.randomUUID());
    category = reportCategoryRepository.save(category);

    template = new JasperTemplate();
    template.setName("connection-usage-" + UUID.randomUUID());
    template.setData(CompiledReports.compile("/sleep-report.jrxml"));
    template.setRequiredRights(new ArrayList<>(Collections.singletonList("REPORTS_VIEW")));
    template.setTemplateParameters(
        new ArrayList<>(Arrays.asList(parameter("choice", "first", "second"),
            parameter("sleepSeconds"))));
    template.setVisible(true);
    template.setCategory(category);
    template = jasperTemplateRepository.save(template);
  }

  @After
  public void tearDown() {
    jasperTemplateRepository.deleteById(template.getId());
    reportCategoryRepository.deleteById(category.getId());
  }

  @Test
  public void generateReportShouldHoldAtMostOneConnectionWhileFilling() {
    assertEquals(0, pool.activeConnections());

    CompletableFuture<Integer> response = CompletableFuture.supplyAsync(this::requestReport);
    List<Integer> samples = pool.sampleUntilDone(response);

    assertEquals(200, response.join().intValue());
    assertTrue("active connections (value x samples): " + PoolSampler.runs(samples),
        PoolSampler.max(samples) <= 1);
    assertEquals(0, pool.activeConnections());
  }

  @Test
  public void generateShouldHoldAtMostOneConnectionWhileFilling() {
    assertEquals(0, pool.activeConnections());

    CompletableFuture<Integer> response = CompletableFuture.supplyAsync(this::requestGenerate);
    List<Integer> samples = pool.sampleUntilDone(response);

    assertEquals(200, response.join().intValue());
    assertTrue("active connections (value x samples): " + PoolSampler.runs(samples),
        PoolSampler.max(samples) <= 1);
    assertEquals(0, pool.activeConnections());
  }

  @Test
  public void generateReportShouldExplainAStoppedQuery() {
    restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .pathParam("id", template.getId())
        .queryParam("sleepSeconds", "8")
        .when()
        .get(REPORT_URL)
        .then()
        .statusCode(500)
        .body("messageKey", is(JasperMessageKeys.ERROR_JASPER_REPORT_QUERY_TIMEOUT))
        .body("message", containsString("5 seconds"));

    // template parameters such as sleepSeconds are free-form, so only the response is checked
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.responseChecks());
    assertEquals(0, pool.activeConnections());
  }

  @Test
  public void otherEndpointsShouldAnswerWhileTheReportPoolIsFull() throws InterruptedException {
    ExecutorService clients = Executors.newFixedThreadPool(3);
    try {
      List<CompletableFuture<Integer>> reports = new ArrayList<>();
      for (int i = 0; i < 3; i++) {
        reports.add(CompletableFuture.supplyAsync(this::requestReport, clients));
      }
      PoolSampler fillPool = new PoolSampler(reportFillDataSource);
      while (fillPool.activeConnections() < 2 && !reports.get(0).isDone()) {
        Thread.sleep(50);
      }
      assertEquals(2, fillPool.activeConnections());

      long start = System.currentTimeMillis();
      RestAssured.given()
          .port(port)
          .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
          .pathParam("id", template.getId())
          .when()
          .get(TEMPLATE_URL)
          .then()
          .statusCode(200);
      long elapsed = System.currentTimeMillis() - start;

      // a lookup that had to wait for a report connection would take about the rest of the 3 s fill
      assertTrue("the template lookup took " + elapsed + " ms", elapsed < 2000);

      start = System.currentTimeMillis();
      RestAssured.given()
          .port(port)
          .when()
          .get(HEALTH_URL)
          .then()
          .statusCode(200);
      elapsed = System.currentTimeMillis() - start;
      assertTrue("the health check took " + elapsed + " ms", elapsed < 2000);
      for (CompletableFuture<Integer> report : reports) {
        assertEquals(200, report.join().intValue());
      }
    } finally {
      clients.shutdownNow();
    }
  }

  @Test
  public void getTemplateShouldReturnParameterOptions() {
    RestAssured.given()
        .port(port)
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .pathParam("id", template.getId())
        .when()
        .get(TEMPLATE_URL)
        .then()
        .statusCode(200)
        .body("templateParameters[0].options", contains("first", "second"));
  }

  private int requestGenerate() {
    Map<String, Object> params = new HashMap<>();
    params.put("format", "pdf");
    Map<String, Object> body = new HashMap<>();
    body.put("name", "sleep");
    body.put("template", Base64.getEncoder().encodeToString(template.getData()));
    body.put("params", params);

    return RestAssured.given()
        .port(port)
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .contentType(MediaType.APPLICATION_JSON_VALUE)
        .body(body)
        .when()
        .post(GENERATE_URL)
        .statusCode();
  }

  private JasperTemplateParameter parameter(String name, String... options) {
    JasperTemplateParameter parameter = new JasperTemplateParameter();
    parameter.setName(name);
    parameter.setOptions(new ArrayList<>(Arrays.asList(options)));
    parameter.setDependencies(new ArrayList<>());
    return parameter;
  }

  private int requestReport() {
    return RestAssured.given()
        .port(port)
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .pathParam("id", template.getId())
        .when()
        .get(REPORT_URL)
        .statusCode();
  }
}
