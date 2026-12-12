---
title: Documentation Inventory
subtitle: Every RideBokking document, what it covers, and where its PDF is
guide: 00
---

# 1. Purpose

This inventory lists all RideBokking documentation in `D:\Claude_Projects\RideBokking\docs` as checked on 13-Dec-2026, so nothing is written twice.
It was made before the user guides were written. **Finding: no documentation PDF existed.** The only PDF files in the project were driver document uploads
(user data in `uploads\driver-docs` and `backend\uploads\driver-docs`), which are not documentation and were not touched.

Existing Markdown files were kept unchanged. The 14 new user guides and this inventory were written in `docs\guides` from the working system
(code, live testing database, screenshots of the running apps) and turned into PDFs in `docs\pdf`.

# 2. New user guides and their PDFs

| No. | Guide (Markdown original) | PDF |
|---|---|---|
| 00 | `docs\guides\00_Documentation_Inventory.md` | `docs\pdf\00_Documentation_Inventory.pdf` |
| 01 | `docs\guides\01_Super_Admin_Guide.md` | `docs\pdf\01_Super_Admin_Guide.pdf` |
| 02 | `docs\guides\02_City_Admin_Guide.md` | `docs\pdf\02_City_Admin_Guide.pdf` |
| 03 | `docs\guides\03_Support_Admin_Guide.md` | `docs\pdf\03_Support_Admin_Guide.pdf` |
| 04 | `docs\guides\04_Bus_Operator_Guide.md` | `docs\pdf\04_Bus_Operator_Guide.pdf` |
| 05 | `docs\guides\05_Driver_Guide.md` | `docs\pdf\05_Driver_Guide.pdf` |
| 06 | `docs\guides\06_Customer_Guide.md` | `docs\pdf\06_Customer_Guide.pdf` |
| 07 | `docs\guides\07_LocalRide_Guide.md` | `docs\pdf\07_LocalRide_Guide.pdf` |
| 08 | `docs\guides\08_FriendlyRide_Guide.md` | `docs\pdf\08_FriendlyRide_Guide.pdf` |
| 09 | `docs\guides\09_BookTheBus_Guide.md` | `docs\pdf\09_BookTheBus_Guide.pdf` |
| 10 | `docs\guides\10_Payments_Refunds_Settlements_Guide.md` | `docs\pdf\10_Payments_Refunds_Settlements_Guide.pdf` |
| 11 | `docs\guides\11_Roles_Permissions_Provisioning_Guide.md` | `docs\pdf\11_Roles_Permissions_Provisioning_Guide.pdf` |
| 12 | `docs\guides\12_Notifications_Languages_Configuration_Guide.md` | `docs\pdf\12_Notifications_Languages_Configuration_Guide.pdf` |
| 13 | `docs\guides\13_Technical_Architecture_Database_API_Guide.md` | `docs\pdf\13_Technical_Architecture_Database_API_Guide.pdf` |
| 14 | `docs\guides\14_Testing_Deployment_APK_Update_Guide.md` | `docs\pdf\14_Testing_Deployment_APK_Update_Guide.pdf` |
| All | Guides 00 to 14 in one file | `docs\pdf\RideBokking_Complete_Project_Documentation.pdf` |

Screenshots: `docs\guides\images` (portal and website screenshots from the running platform; app screenshots from the APK 0.2.2 emulator).
Mobile numbers, emails and names of non-test accounts are masked.

Every guide has the same parts: purpose and users, sign-in address and role, every menu and screen, step-by-step instructions with screenshots,
configuration fields, workflow with examples, backend and database data flow, permissions and security, errors and troubleshooting, and a status table.

# 3. Status labels used in the guides

| Label | Meaning |
|---|---|
| IMPLEMENTED AND TESTED | Built and covered by an automated test or the end-to-end script, and seen working |
| IMPLEMENTED | Built and seen working, but without its own automated test |
| PENDING | Not built yet, or built only partly (says which part) |
| BLOCKED | Needs something outside the project: a paid or external account, a public server, or your approval |

# 4. Existing documents (kept, not changed)

| File | Lines | Covers | Related guide |
|---|---|---|---|
| `01_Project_Overview.md` | 54 | Project goals and services | 13 |
| `02_Functional_Requirements.md` | 92 | Requirements list | all |
| `03_Feature_Implementation_Report.md` | 65 | What was built per module | status tables |
| `04_Technical_Architecture.md` | 110 | Architecture | 13 |
| `05_Database_Documentation.md` | 95 | Tables | 13 |
| `06_API_Documentation.md` | 455 | Endpoint list generated from code (`scripts\docs-pdf\api-doc.js`) | 13 |
| `07_Customer_App_Guide.md` | 74 | Short customer app guide | 06 (replaces as the full guide) |
| `08_Driver_App_Guide.md` | 51 | Short driver guide | 05 |
| `09_Bus_Operator_Guide.md` | 74 | Short operator guide | 04 |
| `10_Admin_Dashboard_Guide.md` | 189 | Admin dashboard | 01, 02, 03 |
| `11_Payment_Integration_Guide.md` | 72 | Sandbox and gateway plan | 10 |
| `12_Security_Documentation.md` | 73 | Security | 11, 13 |
| `13_Testing_Report.md` | 64 | Earlier test results | 14 |
| `14_Deployment_Guide.md` | 50 | Deployment plan | 14 |
| `15_Configuration_Guide.md` | 54 | Settings | 12 |
| `16_Known_Issues.md` | 37 | Known and blocked items | status tables |
| `17_Development_Change_Log.md` | 136 | Change history | – |
| `18_Build_And_Release_Guide.md` | 68 | APK builds | 14 |
| `19_UI_UX_Redesign_Assessment.md` | 113 | Design review | – |
| `20_Platform_Setup_And_Delivery_Guide.md` | 176 | PC setup, signing key backup | 14 |
| `21_Final_Platform_Guide.md` | 311 | Current master guide (read first) | all |
| `Development_Recovery_Report.md` | 109 | Recovery history | – |
| `modules\BookTheBus.md` | 102 | Bus backend module | 09 |
| `modules\Driver.md` | 123 | Driver backend module | 05 |
| `modules\FriendlyRide.md` | 88 | FriendlyRide backend module | 08 |
| `modules\LocalRide.md` | 116 | LocalRide backend module | 07 |
| `modules\MobileApp.md` | 91 | Flutter app | 05, 06 |
| `modules\Support_Safety_Languages.md` | 211 | Support, safety, chatbot, languages, config | 03, 12 |
| `modules\WebDashboards.md` | 115 | Admin and operator web apps | 01–04 |

The older documents 01–20 describe earlier stages in places; where they differ from the user guides, the user guides and `21_Final_Platform_Guide.md`
describe the system as it is on 13-Dec-2026.

# 5. How to rebuild the PDFs

```powershell
cd D:\Claude_Projects\RideBokking\scripts\docs-pdf
npm install
node screenshots.mjs
node build-guides.mjs
node validate-pdfs.mjs
```

`scripts\docs-pdf\build.js` (already in the project) can also turn the older documents 01–21 into PDFs (`RideBokking_Complete_Documentation.pdf`);
it was not needed for this request.
