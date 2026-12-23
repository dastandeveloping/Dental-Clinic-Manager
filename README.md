# Dental Clinic Manager (v2.3.1)

Android application built with Kotlin, Jetpack Compose, Material 3, and Room (`com.dastan.dentalclinicmanager`).

## Features
- **Dashboard & Localization**: Patient and appointment counters, quick actions, and live language/RTL switching for English, Kurdish (`کوردی`), and Arabic (`العربية`).
- **Patients**: Split first/middle/last name registration, automatic permanent patient codes (`A0001`–`Z9999`), date-of-birth picker with automatic age calculation, treatment category filters with custom categories, duplicate name/phone warnings, patient editing (keeping codes unchanged), and search by name, code, or primary/secondary phone.
- **Patient Profile**: Iraqi carrier labels (Korek `075` / Asiacell `077`) with call, copy, and WhatsApp actions, medical record, visits, treatment plans, invoices, payments, and document/photo/X-ray/PDF attachments.
- **Odontogram (Dental Chart)**: Permanent and primary teeth charting by tooth number, surface, and condition with saved findings history.
- **Appointments**: Date and time pickers, Seen/Not seen toggle, Paid/Unpaid reminder toggle, mark completed, and delete confirmation.
- **Invoices & Payments**: Create patient invoices, record partial or full payments with receipt numbers and balance validation, and browse read-only payment history filtered by date.
- **Treatment Plans**: Track patient treatment titles, details, and planned status.

## Data Storage
- Uses local Room database `dental_clinic_manager.db` (schema version 7) with additive migrations `1 -> 2 -> 3 -> 4 -> 5 -> 6 -> 7` preserved from v2.3.1.
