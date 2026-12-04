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

import static org.openlmis.report.i18n.JasperMessageKeys.ERROR_JASPER_REPORT_FORMAT_UNKNOWN;
import static org.openlmis.report.i18n.JasperMessageKeys.ERROR_JASPER_REPORT_GENERATION;
import static org.openlmis.report.i18n.JasperMessageKeys.ERROR_JASPER_REPORT_QUERY_TIMEOUT;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import javax.sql.DataSource;
import net.sf.jasperreports.engine.JRDataSource;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.openlmis.report.domain.JasperTemplate;
import org.openlmis.report.exception.JasperReportViewException;
import org.openlmis.report.exception.ReportQueryTimeoutException;
import org.openlmis.report.utils.JasperReportDeserializer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JasperReportsViewService {
  private static final String PARAM_DATASOURCE = "datasource";
  private static final String QUERY_CANCELED = "57014";

  @Autowired
  @Qualifier("reportFillDataSource")
  private DataSource reportFillDataSource;

  @Value("${reports.fill.query-timeout-seconds}")
  private int queryTimeoutSeconds;

  @Autowired
  private JasperReportDeserializer reportDeserializer;

  /**
   * Create Jasper Report View. Create Jasper Report (".jasper" file) from bytes from Template
   * entity. Set 'Jasper' exporter parameters, JDBC data source, web application context, url to
   * file.
   *
   * @param template template that will be used to create a view (byte[])
   * @param params map of parameters
   * @return created jasper view.
   * @throws JasperReportViewException if there will be any problem with creating the view.
   */
  public byte[] getJasperReportsView(byte[] template, Map<String, Object> params)
      throws JasperReportViewException {

    try {
      JasperReport jasperReport = reportDeserializer.deserialize(template);

      JasperPrint jasperPrint;
      if (params.containsKey(PARAM_DATASOURCE) && params.get(PARAM_DATASOURCE) != null) {
        Object dataSourceParam = params.get(PARAM_DATASOURCE);
        JRDataSource jrDataSource;
        if (dataSourceParam instanceof JRDataSource) {
          jrDataSource = (JRDataSource) dataSourceParam;
        } else if (dataSourceParam instanceof Collection) {
          jrDataSource = new JRBeanCollectionDataSource((Collection<?>) dataSourceParam);
        } else {
          throw new JasperReportViewException(ERROR_JASPER_REPORT_GENERATION);
        }
        jasperPrint = JasperFillManager.fillReport(jasperReport, params, jrDataSource);
      } else {
        try (Connection connection = reportFillDataSource.getConnection()) {
          jasperPrint = JasperFillManager.fillReport(jasperReport, params, connection);
        }
      }
      return prepareReport(jasperPrint, params);
    } catch (IllegalArgumentException iae) {
      throw new JasperReportViewException(iae, ERROR_JASPER_REPORT_FORMAT_UNKNOWN,
          iae.getMessage());
    } catch (Exception e) {
      if (isQueryCanceled(e)) {
        throw new ReportQueryTimeoutException(e, ERROR_JASPER_REPORT_QUERY_TIMEOUT,
            String.valueOf(queryTimeoutSeconds));
      }
      throw new JasperReportViewException(e, ERROR_JASPER_REPORT_GENERATION);
    }
  }

  /**
   * Create Jasper Report View. Create Jasper Report (".jasper" file) from bytes from Template
   * entity. Set 'Jasper' exporter parameters, JDBC data source, web application context, url to
   * file.
   *
   * @param jasperTemplate template that will be used to create a view
   * @param params         map of parameters
   * @return created jasper view.
   * @throws JasperReportViewException if there will be any problem with creating the view.
   */
  public byte[] getJasperReportsView(JasperTemplate jasperTemplate,
                                     Map<String, Object> params) throws JasperReportViewException {
    return getJasperReportsView(jasperTemplate.getData(), params);
  }

  private byte[] prepareReport(JasperPrint jasperPrint, Map<String, Object> params)
      throws JRException {
    return getJasperExporter((String) params.get("format"), jasperPrint).exportReport();
  }

  private JasperExporter getJasperExporter(String format, JasperPrint jasperPrint) {
    switch (format) {
      case "pdf":
        return new JasperPdfExporter(jasperPrint);
      case "csv":
        return new JasperCsvExporter(jasperPrint);
      case "xls":
        return new JasperXlsExporter(jasperPrint);
      case "xlsx":
        return new JasperXlsxExporter(jasperPrint);
      case "html":
        return new JasperHtmlExporter(jasperPrint);
      default:
        throw new IllegalArgumentException(format);
    }
  }

  private static boolean isQueryCanceled(Throwable throwable) {
    for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException
          && QUERY_CANCELED.equals(((SQLException) cause).getSQLState())) {
        return true;
      }
    }
    return false;
  }
}
