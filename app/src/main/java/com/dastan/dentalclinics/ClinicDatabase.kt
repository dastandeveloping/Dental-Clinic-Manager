package com.dastan.dentalclinics

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Index
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "patients", indices = [Index(value = ["code"], unique = true)])
data class Patient(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val code: String,
    val name: String,
    val phone: String = "",
    val age: String = "",
    val dateOfBirth: String = "",
    val gender: String = "",
    val preferredLanguage: String = "En",
    val phone2: String = "",
    val specialty: String = "General",
    val medicalHistory: String = "",
    val notes: String = "",
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    @ColumnInfo(defaultValue = "0") val lastModified: Long = System.currentTimeMillis()
)

@Entity(tableName = "appointments")
data class Appointment(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientName: String,
    val patientCode: String,
    val date: String,
    val time: String,
    val reason: String = "",
    val status: String = "Scheduled",
    @ColumnInfo(defaultValue = "''") val performedToday: String = "",
    @ColumnInfo(defaultValue = "''") val nextVisitPlan: String = "",
    @ColumnInfo(defaultValue = "0") val seen: Boolean = false,
    @ColumnInfo(defaultValue = "0") val reminderPaid: Boolean = false
)

@Entity(tableName = "payments")
data class Payment(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientName: String,
    val amount: String,
    val currency: String,
    val date: String,
    val note: String = "",
    val invoiceId: Int? = null,
    @ColumnInfo(defaultValue = "''") val receiptNumber: String = ""
)

@Entity(tableName = "invoices")
data class Invoice(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val invoiceNumber: String,
    val patientName: String,
    val patientCode: String,
    val serviceDescription: String,
    val totalAmount: String,
    @ColumnInfo(defaultValue = "'IQD'") val currency: String = "IQD",
    val date: String,
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "1") val finalized: Boolean = true,
    @ColumnInfo(defaultValue = "0") val locked: Boolean = false
)


@Entity(tableName = "invoice_services")
data class InvoiceService(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val standardPrice: String,
    val currency: String = "IQD",
    @ColumnInfo(defaultValue = "1") val active: Boolean = true
)

@Entity(tableName = "invoice_line_items", indices = [Index(value = ["invoiceId"])])
data class InvoiceLineItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val invoiceId: Int,
    val serviceName: String,
    val serviceDate: String,
    val toothReference: String = "",
    val status: String = "Planned",
    val price: String,
    val currency: String = "IQD",
    val discountType: String = "NONE",
    val discountValue: String = "0"
)


@Entity(tableName = "daily_exchange_rates", indices = [Index(value = ["date", "currency"], unique = true)])
data class DailyExchangeRate(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val date: String,
    val currency: String = "USD",
    val rateToIqd: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByAccountId: String = "",
    val updatedByName: String = ""
)

@Entity(tableName = "exchange_rate_changes", indices = [Index(value = ["date", "changedAt"])])
data class ExchangeRateChange(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val date: String,
    val currency: String = "USD",
    val previousRate: String,
    val newRate: String,
    val changedAt: Long = System.currentTimeMillis(),
    val changedByAccountId: String = "",
    val changedByName: String = "",
    val managerNotified: Boolean = false
)

@Entity(tableName = "invoice_currency_discounts", indices = [Index(value = ["invoiceId"])])
data class InvoiceCurrencyDiscount(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val invoiceId: Int,
    val currency: String,
    val discountType: String = "NONE",
    val discountValue: String = "0"
)

@Entity(tableName = "treatments")
data class Treatment(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientName: String,
    val title: String,
    val details: String,
    val status: String = "Planned"
)

@Entity(tableName = "patient_attachments")
data class PatientAttachment(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientCode: String,
    val displayName: String,
    val uri: String,
    val mimeType: String,
    val addedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "'PHOTO'") val category: String = "PHOTO",
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "''") val capturedDate: String = ""
)


@Entity(tableName = "implant_cases", indices = [Index(value = ["patientCode"])])
data class ImplantCase(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientCode: String,
    val implantSystem: String = "",
    val implantModel: String = "",
    val toothSite: String = "",
    val diameterMm: String = "",
    val lengthMm: String = "",
    val placementDate: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "implant_stages", indices = [Index(value = ["implantCaseId"])])
data class ImplantStage(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val implantCaseId: Int,
    val stage: String,
    val stageDate: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
@Entity(tableName = "odontogram_entries")
data class OdontogramEntry(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientCode: String,
    val toothNumber: String,
    val surface: String,
    val condition: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface ClinicDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addImplantCase(item: ImplantCase): Long

    @androidx.room.Update
    suspend fun updateImplantCase(item: ImplantCase)

    @Query("SELECT * FROM implant_cases WHERE patientCode = :patientCode ORDER BY updatedAt DESC")
    fun implantCases(patientCode: String): Flow<List<ImplantCase>>

    @Query("SELECT * FROM implant_cases ORDER BY updatedAt DESC")
    fun allImplantCases(): Flow<List<ImplantCase>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addImplantStage(item: ImplantStage)

    @Query("SELECT * FROM implant_stages WHERE implantCaseId = :caseId ORDER BY stageDate, id")
    fun implantStages(caseId: Int): Flow<List<ImplantStage>>

    @Query("DELETE FROM implant_cases WHERE id = :caseId")
    suspend fun deleteImplantCase(caseId: Int)

    @Query("SELECT code FROM patients")
    suspend fun allPatientCodes(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addPatient(item: Patient)

    @androidx.room.Update
    suspend fun updatePatient(item: Patient)

    @Query("UPDATE patients SET archived = 1 WHERE id = :itemId")
    suspend fun archivePatient(itemId: Int)

    @Query("UPDATE patients SET archived = 0 WHERE id = :itemId")
    suspend fun restorePatient(itemId: Int)

    @Query("UPDATE appointments SET patientName = :newName WHERE patientCode = :patientCode")
    suspend fun updateAppointmentPatientName(patientCode: String, newName: String)

    @Query("UPDATE invoices SET patientName = :newName WHERE patientCode = :patientCode")
    suspend fun updateInvoicePatientName(patientCode: String, newName: String)

    @androidx.room.Transaction
    suspend fun updatePatientNameReferences(patientCode: String, oldName: String, newName: String) {
        // Update only records with a stable patient-code link.
        // Legacy payments/treatments without patientCode are intentionally left unchanged
        // to avoid changing another patient's records when names are shared.
        updateAppointmentPatientName(patientCode, newName)
        updateInvoicePatientName(patientCode, newName)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addAppointment(item: Appointment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addPayment(item: Payment)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDailyExchangeRate(item: DailyExchangeRate)

    @Query("SELECT * FROM daily_exchange_rates WHERE date = :date AND currency = :currency LIMIT 1")
    suspend fun getDailyExchangeRate(date: String, currency: String = "USD"): DailyExchangeRate?

    @Query("SELECT * FROM daily_exchange_rates ORDER BY date DESC")
    fun dailyExchangeRates(): Flow<List<DailyExchangeRate>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addExchangeRateChange(item: ExchangeRateChange)

    @Query("SELECT * FROM exchange_rate_changes ORDER BY changedAt DESC")
    fun exchangeRateChanges(): Flow<List<ExchangeRateChange>>

    @Query("SELECT COUNT(*) FROM exchange_rate_changes WHERE managerNotified = 0")
    fun pendingManagerRateNotifications(): Flow<Int>

    @Query("UPDATE exchange_rate_changes SET managerNotified = 1 WHERE id = :changeId")
    suspend fun markManagerRateChangeNotified(changeId: Int)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoice(item: Invoice): Long

    @androidx.room.Transaction
    suspend fun createInvoiceWithLineItems(
        invoice: Invoice,
        items: List<InvoiceLineItem>,
        discounts: List<InvoiceCurrencyDiscount>
    ): Long {
        val newInvoiceId = addInvoice(invoice)
        addInvoiceLineItems(items.map { it.copy(invoiceId = newInvoiceId.toInt()) })
        discounts.forEach { discount ->
            addInvoiceCurrencyDiscount(discount.copy(invoiceId = newInvoiceId.toInt()))
        }
        return newInvoiceId
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addTreatment(item: Treatment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoiceService(item: InvoiceService)

    @androidx.room.Update
    suspend fun updateInvoiceService(item: InvoiceService)

    @Query("SELECT * FROM invoice_services WHERE active = 1 ORDER BY name COLLATE NOCASE")
    fun invoiceServices(): Flow<List<InvoiceService>>

    @Query("SELECT * FROM invoice_services ORDER BY name COLLATE NOCASE")
    fun allInvoiceServices(): Flow<List<InvoiceService>>

    @Query("UPDATE invoice_services SET active = 0 WHERE id = :serviceId")
    suspend fun archiveInvoiceService(serviceId: Int)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoiceLineItem(item: InvoiceLineItem)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoiceLineItems(items: List<InvoiceLineItem>)

    @Query("SELECT * FROM invoice_line_items WHERE invoiceId = :invoiceId ORDER BY id")
    fun invoiceLineItems(invoiceId: Int): Flow<List<InvoiceLineItem>>

    @Query("SELECT * FROM invoice_line_items ORDER BY invoiceId, id")
    fun allInvoiceLineItems(): Flow<List<InvoiceLineItem>>

    @Query("SELECT * FROM invoice_line_items WHERE invoiceId = :invoiceId ORDER BY id")
    suspend fun getInvoiceLineItems(invoiceId: Int): List<InvoiceLineItem>

    @Query("DELETE FROM invoice_line_items WHERE id = :itemId")
    suspend fun deleteInvoiceLineItem(itemId: Int)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoiceCurrencyDiscount(item: InvoiceCurrencyDiscount)

    @Query("SELECT * FROM invoice_currency_discounts WHERE invoiceId = :invoiceId")
    fun invoiceCurrencyDiscounts(invoiceId: Int): Flow<List<InvoiceCurrencyDiscount>>

    @Query("SELECT * FROM invoice_currency_discounts ORDER BY invoiceId, id")
    fun allInvoiceCurrencyDiscounts(): Flow<List<InvoiceCurrencyDiscount>>

    @Query("UPDATE invoices SET locked = :locked WHERE id = :invoiceId")
    suspend fun setInvoiceLocked(invoiceId: Int, locked: Boolean)

    @Query("SELECT COUNT(*) FROM payments WHERE invoiceId = :invoiceId")
    suspend fun invoicePaymentCount(invoiceId: Int): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addAttachment(item: PatientAttachment)

    @androidx.room.Update
    suspend fun updateAttachment(item: PatientAttachment)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOdontogramEntry(item: OdontogramEntry)

    @Query("DELETE FROM odontogram_entries WHERE patientCode = :patientCode AND toothNumber = :toothNumber AND surface = :surface")
    suspend fun clearOdontogramSurface(patientCode: String, toothNumber: String, surface: String)

    @Query("SELECT * FROM odontogram_entries WHERE patientCode = :patientCode ORDER BY toothNumber, surface")
    fun odontogram(patientCode: String): Flow<List<OdontogramEntry>>

    @Query("DELETE FROM odontogram_entries WHERE id = :entryId")
    suspend fun deleteOdontogramEntry(entryId: Int)

    @Query("SELECT * FROM patient_attachments ORDER BY addedAt DESC")
    fun attachments(): Flow<List<PatientAttachment>>

    @Query("DELETE FROM patient_attachments WHERE id = :itemId")
    suspend fun deleteAttachment(itemId: Int)

    @Query("SELECT * FROM patients WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    fun patients(): Flow<List<Patient>>

    @Query("SELECT * FROM patients WHERE archived = 1 ORDER BY name COLLATE NOCASE")
    fun archivedPatients(): Flow<List<Patient>>

    @Query("SELECT * FROM appointments ORDER BY date, time")
    fun appointments(): Flow<List<Appointment>>

    @Query("SELECT * FROM payments ORDER BY id DESC")
    fun payments(): Flow<List<Payment>>

    @Query("SELECT * FROM invoices ORDER BY id DESC")
    fun invoices(): Flow<List<Invoice>>

    @Query("SELECT * FROM payments WHERE invoiceId = :invoiceId ORDER BY id DESC")
    fun invoicePayments(invoiceId: Int): Flow<List<Payment>>

    @Query("SELECT * FROM treatments ORDER BY id DESC")
    fun treatments(): Flow<List<Treatment>>

    @Query("UPDATE appointments SET status = :newStatus WHERE id = :appointmentId")
    suspend fun updateAppointmentStatus(appointmentId: Int, newStatus: String)

    @Query("UPDATE appointments SET seen = :value WHERE id = :appointmentId")
    suspend fun updateAppointmentSeen(appointmentId: Int, value: Boolean)

    @Query("UPDATE appointments SET reminderPaid = :value WHERE id = :appointmentId")
    suspend fun updateAppointmentReminderPaid(appointmentId: Int, value: Boolean)

    @Query("DELETE FROM patients WHERE id = :itemId")
    suspend fun deletePatient(itemId: Int)

    @Query("DELETE FROM appointments WHERE id = :itemId")
    suspend fun deleteAppointment(itemId: Int)

    @Query("SELECT * FROM patients ORDER BY code")
    suspend fun allPatientsList(): List<Patient>

    @Query("SELECT * FROM appointments ORDER BY date, time")
    suspend fun allAppointmentsList(): List<Appointment>

    @Query("SELECT * FROM invoices ORDER BY id")
    suspend fun allInvoicesList(): List<Invoice>

    @Query("SELECT * FROM invoice_line_items ORDER BY invoiceId, id")
    suspend fun allInvoiceLineItemsList(): List<InvoiceLineItem>

    @Query("SELECT * FROM invoice_currency_discounts ORDER BY invoiceId, id")
    suspend fun allInvoiceDiscountsList(): List<InvoiceCurrencyDiscount>

    @Query("SELECT * FROM payments ORDER BY id")
    suspend fun allPaymentsList(): List<Payment>

    @Query("SELECT * FROM invoice_services ORDER BY id")
    suspend fun allInvoiceServicesList(): List<InvoiceService>

    @Query("SELECT * FROM treatments ORDER BY id")
    suspend fun allTreatmentsList(): List<Treatment>

    @Query("SELECT * FROM odontogram_entries ORDER BY patientCode, toothNumber, surface")
    suspend fun allOdontogramEntriesList(): List<OdontogramEntry>

    @Query("SELECT * FROM daily_exchange_rates ORDER BY date")
    suspend fun allDailyExchangeRatesList(): List<DailyExchangeRate>

    @Query("SELECT * FROM patient_attachments ORDER BY addedAt DESC")
    suspend fun allAttachmentsList(): List<PatientAttachment>
}

@Database(
    entities = [Patient::class, Appointment::class, Payment::class, Invoice::class, InvoiceService::class, InvoiceLineItem::class, InvoiceCurrencyDiscount::class, Treatment::class, PatientAttachment::class, OdontogramEntry::class, DailyExchangeRate::class, ExchangeRateChange::class, ImplantCase::class, ImplantStage::class],
    version = 15,
    exportSchema = false
)
abstract class ClinicDatabase : RoomDatabase() {
    abstract fun clinicDao(): ClinicDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS patient_attachments (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, patientCode TEXT NOT NULL, displayName TEXT NOT NULL, uri TEXT NOT NULL, mimeType TEXT NOT NULL, addedAt INTEGER NOT NULL)")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE patients ADD COLUMN dateOfBirth TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE patients ADD COLUMN phone2 TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE patients ADD COLUMN specialty TEXT NOT NULL DEFAULT 'General'")
                db.execSQL("ALTER TABLE appointments ADD COLUMN performedToday TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE appointments ADD COLUMN nextVisitPlan TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS odontogram_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, patientCode TEXT NOT NULL, toothNumber TEXT NOT NULL, surface TEXT NOT NULL, condition TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE appointments ADD COLUMN seen INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE appointments ADD COLUMN reminderPaid INTEGER NOT NULL DEFAULT 0")
            }
        }
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS invoices (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, invoiceNumber TEXT NOT NULL, patientName TEXT NOT NULL, patientCode TEXT NOT NULL, serviceDescription TEXT NOT NULL, totalAmount TEXT NOT NULL, currency TEXT NOT NULL DEFAULT 'IQD', date TEXT NOT NULL, note TEXT NOT NULL DEFAULT '', finalized INTEGER NOT NULL DEFAULT 1)")
                db.execSQL("ALTER TABLE payments ADD COLUMN invoiceId INTEGER")
                db.execSQL("ALTER TABLE payments ADD COLUMN receiptNumber TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE patients ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
            }
        }
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE patients ADD COLUMN gender TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE patients ADD COLUMN preferredLanguage TEXT NOT NULL DEFAULT 'En'")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE invoices ADD COLUMN locked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS invoice_services (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, standardPrice TEXT NOT NULL, currency TEXT NOT NULL DEFAULT 'IQD', active INTEGER NOT NULL DEFAULT 1)")
                db.execSQL("CREATE TABLE IF NOT EXISTS invoice_line_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, invoiceId INTEGER NOT NULL, serviceName TEXT NOT NULL, serviceDate TEXT NOT NULL, toothReference TEXT NOT NULL DEFAULT '', status TEXT NOT NULL DEFAULT 'Planned', price TEXT NOT NULL, currency TEXT NOT NULL DEFAULT 'IQD', discountType TEXT NOT NULL DEFAULT 'NONE', discountValue TEXT NOT NULL DEFAULT '0')")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_invoice_line_items_invoiceId ON invoice_line_items(invoiceId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS invoice_currency_discounts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, invoiceId INTEGER NOT NULL, currency TEXT NOT NULL, discountType TEXT NOT NULL DEFAULT 'NONE', discountValue TEXT NOT NULL DEFAULT '0')")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_invoice_currency_discounts_invoiceId ON invoice_currency_discounts(invoiceId)")
                // Preserve every legacy invoice by representing its old single service as a line item.
                db.execSQL("INSERT INTO invoice_line_items (invoiceId, serviceName, serviceDate, toothReference, status, price, currency, discountType, discountValue) SELECT id, serviceDescription, date, '', 'Completed', totalAmount, currency, 'NONE', '0' FROM invoices")
            }
        }

        /**
         * Installs the patient activity triggers.
         *
         * The patient profile trigger deliberately watches profile columns only.
         * Its own lastModified update therefore does not satisfy its WHEN clause,
         * preventing recursive updates of the patients table.
         */
        private fun installPatientActivityTriggers(db: SupportSQLiteDatabase) {
            val triggerNames = listOf(
                "trg_patient_profile_modified",
                "trg_appointment_insert", "trg_appointment_update", "trg_appointment_delete",
                "trg_invoice_insert", "trg_invoice_update", "trg_invoice_delete",
                "trg_payment_insert", "trg_payment_update", "trg_payment_delete",
                "trg_lineitem_insert", "trg_lineitem_update", "trg_lineitem_delete",
                "trg_currency_discount_insert", "trg_currency_discount_update", "trg_currency_discount_delete",
                "trg_treatment_insert", "trg_treatment_update", "trg_treatment_delete",
                "trg_attachment_insert", "trg_attachment_update", "trg_attachment_delete",
                "trg_odontogram_insert", "trg_odontogram_update", "trg_odontogram_delete"
            )
            triggerNames.forEach { db.execSQL("DROP TRIGGER IF EXISTS $it") }

            val timestamp = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"

            db.execSQL("""
                CREATE TRIGGER trg_patient_profile_modified
                AFTER UPDATE ON patients
                WHEN OLD.code IS NOT NEW.code
                  OR OLD.name IS NOT NEW.name
                  OR OLD.phone IS NOT NEW.phone
                  OR OLD.age IS NOT NEW.age
                  OR OLD.dateOfBirth IS NOT NEW.dateOfBirth
                  OR OLD.gender IS NOT NEW.gender
                  OR OLD.preferredLanguage IS NOT NEW.preferredLanguage
                  OR OLD.phone2 IS NOT NEW.phone2
                  OR OLD.specialty IS NOT NEW.specialty
                  OR OLD.medicalHistory IS NOT NEW.medicalHistory
                  OR OLD.notes IS NOT NEW.notes
                  OR OLD.archived IS NOT NEW.archived
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE id = NEW.id;
                END
            """.trimIndent())

            db.execSQL("""
                CREATE TRIGGER trg_appointment_insert AFTER INSERT ON appointments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE code = NEW.patientCode;
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_appointment_update AFTER UPDATE ON appointments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code IN (OLD.patientCode, NEW.patientCode);
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_appointment_delete AFTER DELETE ON appointments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE code = OLD.patientCode;
                END
            """.trimIndent())

            db.execSQL("""
                CREATE TRIGGER trg_invoice_insert AFTER INSERT ON invoices
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE code = NEW.patientCode;
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_invoice_update AFTER UPDATE ON invoices
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code IN (OLD.patientCode, NEW.patientCode);
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_invoice_delete AFTER DELETE ON invoices
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE code = OLD.patientCode;
                END
            """.trimIndent())

            db.execSQL("""
                CREATE TRIGGER trg_payment_insert AFTER INSERT ON payments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code = (SELECT patientCode FROM invoices WHERE id = NEW.invoiceId);
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_payment_update AFTER UPDATE ON payments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code IN (SELECT patientCode FROM invoices WHERE id IN (OLD.invoiceId, NEW.invoiceId));
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_payment_delete AFTER DELETE ON payments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code = (SELECT patientCode FROM invoices WHERE id = OLD.invoiceId);
                END
            """.trimIndent())

            db.execSQL("""
                CREATE TRIGGER trg_lineitem_insert AFTER INSERT ON invoice_line_items
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code = (SELECT patientCode FROM invoices WHERE id = NEW.invoiceId);
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_lineitem_update AFTER UPDATE ON invoice_line_items
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code IN (SELECT patientCode FROM invoices WHERE id IN (OLD.invoiceId, NEW.invoiceId));
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_lineitem_delete AFTER DELETE ON invoice_line_items
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code = (SELECT patientCode FROM invoices WHERE id = OLD.invoiceId);
                END
            """.trimIndent())

            db.execSQL("""
                CREATE TRIGGER trg_currency_discount_insert AFTER INSERT ON invoice_currency_discounts
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code = (SELECT patientCode FROM invoices WHERE id = NEW.invoiceId);
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_currency_discount_update AFTER UPDATE ON invoice_currency_discounts
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code IN (SELECT patientCode FROM invoices WHERE id IN (OLD.invoiceId, NEW.invoiceId));
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_currency_discount_delete AFTER DELETE ON invoice_currency_discounts
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code = (SELECT patientCode FROM invoices WHERE id = OLD.invoiceId);
                END
            """.trimIndent())

            db.execSQL("""
                CREATE TRIGGER trg_treatment_insert AFTER INSERT ON treatments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE name = NEW.patientName;
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_treatment_update AFTER UPDATE ON treatments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE name IN (OLD.patientName, NEW.patientName);
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_treatment_delete AFTER DELETE ON treatments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE name = OLD.patientName;
                END
            """.trimIndent())

            db.execSQL("""
                CREATE TRIGGER trg_attachment_insert AFTER INSERT ON patient_attachments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE code = NEW.patientCode;
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_attachment_update AFTER UPDATE ON patient_attachments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code IN (OLD.patientCode, NEW.patientCode);
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_attachment_delete AFTER DELETE ON patient_attachments
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE code = OLD.patientCode;
                END
            """.trimIndent())

            db.execSQL("""
                CREATE TRIGGER trg_odontogram_insert AFTER INSERT ON odontogram_entries
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE code = NEW.patientCode;
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_odontogram_update AFTER UPDATE ON odontogram_entries
                BEGIN
                    UPDATE patients SET lastModified = $timestamp
                    WHERE code IN (OLD.patientCode, NEW.patientCode);
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER trg_odontogram_delete AFTER DELETE ON odontogram_entries
                BEGIN
                    UPDATE patients SET lastModified = $timestamp WHERE code = OLD.patientCode;
                END
            """.trimIndent())
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE patients ADD COLUMN lastModified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE patients SET lastModified = CAST(strftime('%s','now') AS INTEGER) * 1000")
                installPatientActivityTriggers(db)
            }
        }

        // Repairs the recursive version-11 trigger on existing installations.
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                installPatientActivityTriggers(db)
            }
        }


        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS daily_exchange_rates (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, date TEXT NOT NULL, currency TEXT NOT NULL DEFAULT 'USD', rateToIqd TEXT NOT NULL, updatedAt INTEGER NOT NULL, updatedByAccountId TEXT NOT NULL DEFAULT '', updatedByName TEXT NOT NULL DEFAULT '')")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_daily_exchange_rates_date_currency ON daily_exchange_rates(date, currency)")
                db.execSQL("CREATE TABLE IF NOT EXISTS exchange_rate_changes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, date TEXT NOT NULL, currency TEXT NOT NULL DEFAULT 'USD', previousRate TEXT NOT NULL, newRate TEXT NOT NULL, changedAt INTEGER NOT NULL, changedByAccountId TEXT NOT NULL DEFAULT '', changedByName TEXT NOT NULL DEFAULT '', managerNotified INTEGER NOT NULL DEFAULT 0)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_exchange_rate_changes_date_changedAt ON exchange_rate_changes(date, changedAt)")
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE patient_attachments ADD COLUMN category TEXT NOT NULL DEFAULT 'PHOTO'")
                db.execSQL("ALTER TABLE patient_attachments ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE patient_attachments ADD COLUMN capturedDate TEXT NOT NULL DEFAULT ''")
                // Auto-classify existing attachments safely based on mimeType / filename.
                db.execSQL(
                    """
                    UPDATE patient_attachments
                    SET category = CASE
                        WHEN LOWER(displayName) LIKE '%xray%'
                          OR LOWER(displayName) LIKE '%x-ray%'
                          OR LOWER(displayName) LIKE '%x_ray%'
                          OR LOWER(displayName) LIKE '%opg%'
                          OR LOWER(displayName) LIKE '%panoram%'
                          OR LOWER(displayName) LIKE '%cbct%'
                          OR LOWER(displayName) LIKE '%periapical%'
                          OR LOWER(displayName) LIKE '%bitewing%'
                          OR LOWER(displayName) LIKE '%ceph%' THEN 'XRAY'
                        WHEN LOWER(mimeType) LIKE 'image/%' THEN 'PHOTO'
                        ELSE 'DOCUMENT'
                    END
                    """.trimIndent()
                )
            }
        }


        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS implant_cases (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, patientCode TEXT NOT NULL, implantSystem TEXT NOT NULL DEFAULT '', implantModel TEXT NOT NULL DEFAULT '', toothSite TEXT NOT NULL DEFAULT '', diameterMm TEXT NOT NULL DEFAULT '', lengthMm TEXT NOT NULL DEFAULT '', placementDate TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL DEFAULT '', createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_implant_cases_patientCode ON implant_cases(patientCode)")
                db.execSQL("CREATE TABLE IF NOT EXISTS implant_stages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, implantCaseId INTEGER NOT NULL, stage TEXT NOT NULL, stageDate TEXT NOT NULL, notes TEXT NOT NULL DEFAULT '', createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_implant_stages_implantCaseId ON implant_stages(implantCaseId)")
            }
        }
        private val INSTANCES: MutableMap<String, ClinicDatabase> = mutableMapOf()
        private const val LEGACY_DB_NAME = "dental_clinics.db"
        private const val DB_PREFS_NAME = "clinic_database_registry"
        private const val KEY_LEGACY_MIGRATED_TO = "legacy_db_migrated_to_clinic"

        fun databaseNameForClinic(clinicId: String?): String {
            val key = sanitizeClinicStorageKey(clinicId)
            return if (key == "default") LEGACY_DB_NAME else "dental_clinics_$key.db"
        }

        private fun migrateLegacyDbIfNeeded(appContext: Context, clinicKey: String, targetDbName: String) {
            if (clinicKey == "default") return
            val prefs = appContext.getSharedPreferences(DB_PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.getString(KEY_LEGACY_MIGRATED_TO, null).isNullOrBlank()) return

            val legacyFile = appContext.getDatabasePath(LEGACY_DB_NAME)
            val targetFile = appContext.getDatabasePath(targetDbName)
            if (!legacyFile.exists() || targetFile.exists()) {
                if (targetFile.exists()) {
                    prefs.edit().putString(KEY_LEGACY_MIGRATED_TO, clinicKey).apply()
                }
                return
            }

            // Close any open handle to the legacy default DB so WAL/SHM flush before copying.
            INSTANCES.remove("default")?.let { db ->
                runCatching { db.close() }
            }

            runCatching {
                targetFile.parentFile?.mkdirs()
                legacyFile.copyTo(targetFile, overwrite = false)
                listOf("-wal", "-shm").forEach { suffix ->
                    val extraSrc = java.io.File(legacyFile.path + suffix)
                    val extraDst = java.io.File(targetFile.path + suffix)
                    if (extraSrc.exists() && !extraDst.exists()) {
                        extraSrc.copyTo(extraDst, overwrite = false)
                    }
                }
                prefs.edit().putString(KEY_LEGACY_MIGRATED_TO, clinicKey).apply()
            }
        }

        fun get(context: Context, clinicId: String? = null): ClinicDatabase {
            val key = sanitizeClinicStorageKey(clinicId)
            return synchronized(this) {
                INSTANCES[key]?.takeIf { it.isOpen } ?: run {
                    val appContext = context.applicationContext
                    val dbName = databaseNameForClinic(clinicId)
                    migrateLegacyDbIfNeeded(appContext, key, dbName)
                    Room.databaseBuilder(
                        appContext,
                        ClinicDatabase::class.java,
                        dbName
                    ).addMigrations(
                        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                        MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                        MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
                        MIGRATION_13_14, MIGRATION_14_15
                    ).addCallback(object : RoomDatabase.Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            installPatientActivityTriggers(db)
                        }
                    }).build().also { INSTANCES[key] = it }
                }
            }
        }
    }
}

/**
 * Normalizes a clinic ID into a safe, deterministic filesystem & database key.
 * Distinct clinic UUIDs stay strictly separated; blank/null falls back to "default".
 */
internal fun sanitizeClinicStorageKey(clinicId: String?): String {
    val cleaned = clinicId
        ?.trim()
        ?.lowercase(java.util.Locale.US)
        ?.replace(Regex("[^a-z0-9_-]"), "_")
        ?.replace(Regex("_+"), "_")
        ?.trim('_', '-')
        .orEmpty()
    return cleaned.take(40).ifBlank { "default" }
}

