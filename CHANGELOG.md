1.2.4 / WIP
==================
- [OPSD-140](https://openlmis.atlassian.net/browse/OPSD-140)
  - A report run holds one database connection during the fill and none while the file is
    exported; it used to hold two
  - Reports are filled from a pool of their own, sized by `REPORT_FILL_POOL_SIZE` (default 4),
    so slow reports can no longer take the connections the rest of the service needs
  - Report queries stop after `REPORT_QUERY_TIMEOUT_SECONDS` (default 300; 0 means no limit), and
    the user gets a message saying so. The limit applies per SQL statement, so a report with
    subreports can run longer in total

1.2.3 / 2026-12-16
==================
- [OPSD-141](https://openlmis.atlassian.net/browse/OPSD-141)
  - The Expired Item, Near Expiring Item, Item Ledger, Distribution Summary and Slow Moving Item
    reports pass the facility, product, category, receiving facility and geographic zone filters
    to the query as parameters instead of inserting them into the SQL text

1.2.2 / 2026-12-07
==================
- [OPSD-139](https://openlmis.atlassian.net/browse/OPSD-139)
  - The Stock On Hand report no longer runs for hours on large data sets
  - The Expired Item and Near Expiring Item reports no longer take minutes on large data sets

1.2.1 / 2026-11-23
==================
- [OPSD-130](https://openlmis.atlassian.net/browse/OPSD-130)
  - The Issue Voucher (order printout) now shows the names of the users who authorized,
    approved and released the requisition

1.2.0 / 2026-10-29
==================
- [OPSD-123](https://openlmis.atlassian.net/browse/OPSD-123)
  - Aligned with core openlmis-report 1.6.0 (OpenLMIS 3.20); the Gambia order printout and the
    district/region lookup are kept on top of it
  - Added the Superset guest token endpoint for embedded dashboards and the optional
    `embeddedUuid` on dashboard reports
  - Exposed Prometheus metrics at `/actuator/prometheus` and the health check used by Consul
  - `POST /api/reports/generate` now accepts service-level tokens only
  - Pick Pack List no longer drops trade items shipped against commodity type order lines
    (ported OLMIS-8347)
  - Item Ledger no longer counts cancelled issues and receipts (stock event reversals) in the
    Issued and Received totals
  - Stock Receive Report no longer lists receipts that were cancelled (stock event reversals)
  - Regular vs Emergency Orders report no longer counts cancelled orders
  - The Issue Voucher (order printout) shows the order status in its header
- [OPSD-104](https://openlmis.atlassian.net/browse/OPSD-104)
  - Order Fill Rate and Emergency Vs Regular Orders reports can be filtered by product category;
    Order Fill Rate counts only the selected category's order and shipment lines
  - Start Date and End Date of both reports are picked from a calendar
  - Both reports use the Stock Receive Report layout: the selected filters are shown in the header,
    and the title, filters and column headers are printed even when no data matches
- [OPSD-106](https://openlmis.atlassian.net/browse/OPSD-106)
  - Added new AMC Report showing total distribution, days out of stock, SOH and AMC per product

1.1.6 / 2026-09-18
==================
- [OPSD-101](https://openlmis.atlassian.net/browse/OPSD-101)
  - Item Ledger and Periodic Stock On Hand Summary no longer clip values that do not fit on
    one line; cells grow to fit their content in every export format, so long product names
    keep the pack size that distinguishes them
- [OPSD-103](https://openlmis.atlassian.net/browse/OPSD-103)
  - Item Ledger report now includes movements from the first and last day of the selected range
- [ODRC-24](https://openlmis.atlassian.net/browse/ODRC-24)
  - Added POST /api/reports/generate, which renders a report from another service
  - Reports can be filled from a data source supplied by the caller instead of the replication
    database connection
  - A template declaring a headerTemplate parameter gets a global header compiled from
    /config/reports/GlobalHeaderPortrait.jrxml or GlobalHeaderLandscape.jrxml, with values taken
    from /config/reports/header_config.properties
- [OLMIS-8224](https://openlmis.atlassian.net/browse/OLMIS-8224)
  - Report translations are pulled from the shared openlmis-report.report-translations Transifex
    resource and bound to JasperReports
  - Single labels can be overridden per deployment with a bundle mounted under
    /config/reports/resourceBundles
- [OLMIS-8223](https://openlmis.atlassian.net/browse/OLMIS-8223)
  - Fixed messages losing an apostrophe together with any placeholder following it
- [OLMIS-8231](https://openlmis.atlassian.net/browse/OLMIS-8231)
  - Report parameters keep the order in which they are declared in the .jrxml file
- [OLMIS-8235](https://openlmis.atlassian.net/browse/OLMIS-8235)
  - Replacing an existing report template requires override=true, and an override no longer wipes
    parameter metadata or fails with HTTP 500 for templates with parameter dependencies
- [OPSD-105](https://openlmis.atlassian.net/browse/OPSD-105)
  - Added new Stock Receive Report listing stock received from valid sources
    (product code, product name, received from, batch, expiry, quantity received,
    date received)
- [OLMIS-8281](https://openlmis.atlassian.net/browse/OLMIS-8281)
  - Added the CANCELLED status to the order status enum, so the Order report no longer fails
    to generate for a cancelled order
- Fixed a NullPointerException when a report parameter was sent with a different casing than
  the one declared in the template

1.1.5 / 2026-05-11
==================
- [OPSD-90](https://openlmis.atlassian.net/browse/OPSD-90)
  - Item Ledger report now filters out products that are inactive in the program

1.1.4 / 2026-02-10
==================
- [OPSD-76](https://openlmis.atlassian.net/browse/OPSD-76) 
  - Fixed issue with Distribution Summary Report not picking data from the requisition-less orders
  - Added date pickers in the report instead of text inputs

1.1.3 / 2025-12-04
==================
- [OPSD-63](https://openlmis.atlassian.net/browse/OPSD-63) 
  - Periodic Stock On Hand Summary pulling correct data but duplicating records

1.1.2 / 2025-09-23
==================

- [OPSD-65](https://openlmis.atlassian.net/browse/OPSD-65)
    - Item Ledger Report
      - Fixed typos
      - Changed naming of some columns for better alignment
      - Added possibility to filter by parent zone
      - Added data pickers in place of text data fields

1.1.1 / 2025-09-19
==================

- [OPSD-52](https://openlmis.atlassian.net/browse/OPSD-52)
  - Expired & Near-Expiring Item Reports: Added a new filter for Geographic Zone
- [OPSD-54](https://openlmis.atlassian.net/browse/OPSD-54)
  - Item Ledger Report: Stock on hand is now retrieved based on the selected date

1.1.0 / 2025-05-16
==================

* Updated dev, rsyslog and service-base image versions
* Added lombok annotation processor dependency
* Upgraded javers to 5.13.2
* Added Dashboard reports functionality
  * Allows permitted users to add, manage and view Dashboard reports (currently PowerBI and Superset)
  * Both Dashboard and Jasper Reports are grouped now by Report Categories
  * `/api/reports/dashboardReports`
    * `GET /{id}`, `GET`, `GET /availableReports`, `DELETE /{id}`, `POST`, `PUT /{id}`
  * `/api/reports/reportCategories`
    * `GET /{id}`, `GET`, `POST`, `PUT /{id}`, `DELETE`
  * **Requires rights, which were added in the [referencedata service 15.2.9](https://github.com/OpenLMIS/openlmis-referencedata/tree/rel-15.2.9)**
* Added support for XLSX report generation
* Added Point in time Stock on Hand summary report
* Added Periodic Stock on Hand summary report
* User ID has been passed for report generation in order to restrict displayed data inside the report
* Improved test coverage

1.0.0 / 2025-01-13
==================

Initial release of gambia-reports service
