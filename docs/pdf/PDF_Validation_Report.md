# PDF validation report

Checked 13/12/2026, 00:04:47 (India time) with `scripts/docs-pdf/validate-pdfs.mjs`.

Checks per PDF: opens, page count, text on every page, guide title and every section heading of the Markdown original present, screenshots drawn ≥ screenshots in the Markdown, no non-test mobile number, no email outside example.com/.org, no name of a non-test account (2 names checked from the live testing database).

| PDF | Pages | Size (KB) | Sections checked | Screenshots in Markdown | Pictures drawn | Result |
|---|---|---|---|---|---|---|
| 00_Documentation_Inventory.pdf | 5 | 168 | 5 | 0 | 0 | PASS |
| 01_Super_Admin_Guide.pdf | 34 | 2199 | 16 | 29 | 29 | PASS |
| 02_City_Admin_Guide.pdf | 15 | 723 | 16 | 10 | 10 | PASS |
| 03_Support_Admin_Guide.pdf | 13 | 853 | 10 | 11 | 11 | PASS |
| 04_Bus_Operator_Guide.pdf | 19 | 1202 | 18 | 16 | 16 | PASS |
| 05_Driver_Guide.pdf | 15 | 781 | 12 | 10 | 10 | PASS |
| 06_Customer_Guide.pdf | 32 | 2572 | 12 | 30 | 30 | PASS |
| 07_LocalRide_Guide.pdf | 12 | 925 | 14 | 7 | 7 | PASS |
| 08_FriendlyRide_Guide.pdf | 10 | 400 | 10 | 5 | 5 | PASS |
| 09_BookTheBus_Guide.pdf | 10 | 586 | 11 | 5 | 5 | PASS |
| 10_Payments_Refunds_Settlements_Guide.pdf | 10 | 600 | 11 | 7 | 7 | PASS |
| 11_Roles_Permissions_Provisioning_Guide.pdf | 10 | 469 | 12 | 4 | 4 | PASS |
| 12_Notifications_Languages_Configuration_Guide.pdf | 13 | 696 | 12 | 5 | 5 | PASS |
| 13_Technical_Architecture_Database_API_Guide.pdf | 16 | 701 | 10 | 1 | 1 | PASS |
| 14_Testing_Deployment_APK_Update_Guide.pdf | 9 | 390 | 11 | 2 | 2 | PASS |
| RideBokking_Complete_Project_Documentation.pdf | 213 | 9819 | 195 | 142 | 142 | PASS |
