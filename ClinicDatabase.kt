package com.dastan.dentalclinicmanager

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Index
import androidx.room.ForeignKey
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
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
    val phone2: String = "",
    val specialty: String = "General",
    val medicalHistory: String = "",
    val notes: String = ""
)


@Entity(tableName = "patient_code_sequence")
data class PatientCodeSequence(
    @PrimaryKey val id: Int = 1,
    val lastCode: String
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
    @ColumnInfo(defaultValue = "1") val finalized: Boolean = true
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
    val addedAt: Long = System.currentTimeMillis()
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



@Entity(tableName = "dentists")
data class DentistProfile(
    @PrimaryKey val dentistId: String,
    val displayName: String,
    val email: String,
    val role: String,
    val isActive: Boolean,
    val createdAt: Long
)

@Entity(
    tableName = "patient_treatment_categories",
    indices = [Index(value = ["patientId"]), Index(value = ["patientId", "category"], unique = true)],
    foreignKeys = [ForeignKey(entity = Patient::class, parentColumns = ["id"], childColumns = ["patientId"], onDelete = ForeignKey.NO_ACTION)]
)
data class PatientTreatmentCategory(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientId: Int,
    val category: String,
    val status: String,
    val responsibleDentistId: String?,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "invoice_items",
    indices = [Index(value = ["invoiceId"])],
    foreignKeys = [ForeignKey(entity = Invoice::class, parentColumns = ["id"], childColumns = ["invoiceId"], onDelete = ForeignKey.NO_ACTION)]
)
data class InvoiceLineItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val invoiceId: Int,
    val description: String,
    val treatmentDate: String,
    val toothReference: String?,
    val status: String,
    val amount: String,
    val currency: String,
    val createdAt: Long
)

@Entity(
    tableName = "patient_media",
    indices = [Index(value = ["patientId"])],
    foreignKeys = [ForeignKey(entity = Patient::class, parentColumns = ["id"], childColumns = ["patientId"], onDelete = ForeignKey.NO_ACTION)]
)
data class PatientMedia(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientId: Int,
    val uri: String,
    val mimeType: String,
    val category: String,
    val notes: String,
    val addedAt: Long,
    val relatedAppointmentId: Int?,
    val relatedTreatmentId: Int?
)

@Entity(tableName = "patient_assignments", indices = [Index(value = ["patientId", "dentistId"], unique = true), Index(value = ["dentistId"])])
data class PatientAssignment(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val patientId: Int,
    val dentistId: String,
    val assignedAt: Long
)

@Entity(tableName = "audit_events", indices = [Index(value = ["entityType", "entityId"]), Index(value = ["occurredAt"])])
data class AuditEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actorDentistId: String?,
    val entityType: String,
    val entityId: String,
    val action: String,
    val occurredAt: Long,
    val details: String
)

@Entity(tableName = "sync_queue", indices = [Index(value = ["status", "createdAt"])])
data class SyncQueueItem(
    @PrimaryKey val operationId: String,
    val entityType: String,
    val entityId: String,
    val operationType: String,
    val payloadJson: String,
    val createdAt: Long,
    val retryCount: Int,
    val status: String,
    val lastError: String?
)


@Dao
interface ClinicDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addPatient(item: Patient): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addPatientTreatmentCategories(items: List<PatientTreatmentCategory>)

    // Create the initial sequence row on fresh installs as well as migrated databases.
    // The INSERT...SELECT also resumes after the highest existing patient code if the row is missing.
    @Query("INSERT OR IGNORE INTO patient_code_sequence (id, lastCode) SELECT 1, COALESCE(MAX(code), 'A0000') FROM patients WHERE length(code) = 5 AND code GLOB '[A-Z][0-9][0-9][0-9][0-9]'")
    suspend fun ensurePatientCodeSequence()

    @Query("SELECT lastCode FROM patient_code_sequence WHERE id = 1")
    suspend fun lastGeneratedPatientCode(): String?

    @Query("UPDATE patient_code_sequence SET lastCode = :code WHERE id = 1")
    suspend fun updatePatientCodeSequence(code: String)

    /** Generates the next A0001-Z9999 code and inserts the patient in one transaction. */
    @Transaction
    suspend fun addPatientWithGeneratedCode(patient: Patient, categories: List<String>): Patient {
        ensurePatientCodeSequence()
        val previous = lastGeneratedPatientCode() ?: "A0000"
        val previousIndex = (previous[0] - 'A') * 9999 + (previous.substring(1).toIntOrNull() ?: 0)
        val nextIndex = previousIndex + 1
        if (nextIndex !in 1..(26 * 9999)) {
            throw IllegalStateException("Patient code capacity reached (Z9999).")
        }
        val letter = 'A' + ((nextIndex - 1) / 9999)
        val number = ((nextIndex - 1) % 9999) + 1
        val generated = "$letter${number.toString().padStart(4, '0')}"
        updatePatientCodeSequence(generated)
        val saved = patient.copy(code = generated)
        val insertedId = addPatient(saved).toInt()
        val insertedPatient = saved.copy(id = insertedId)
        val now = System.currentTimeMillis()
        if (categories.isNotEmpty()) {
            addPatientTreatmentCategories(categories.distinct().map { category ->
                PatientTreatmentCategory(
                    patientId = insertedPatient.id,
                    category = category,
                    status = "Active",
                    responsibleDentistId = null,
                    createdAt = now,
                    updatedAt = now
                )
            })
        }
        return insertedPatient
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addAppointment(item: Appointment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addPayment(item: Payment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoice(item: Invoice): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addTreatment(item: Treatment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addAttachment(item: PatientAttachment)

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

    @Query("SELECT * FROM patients ORDER BY name COLLATE NOCASE")
    fun patients(): Flow<List<Patient>>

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

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addDentistProfile(item: DentistProfile)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addPatientTreatmentCategory(item: PatientTreatmentCategory)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoiceLineItem(item: InvoiceLineItem)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addPatientMedia(item: PatientMedia)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun assignPatient(item: PatientAssignment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addAuditEvent(item: AuditEvent)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun enqueueSyncOperation(item: SyncQueueItem)

    @Query("SELECT * FROM dentists WHERE isActive = 1 ORDER BY displayName COLLATE NOCASE")
    fun activeDentists(): Flow<List<DentistProfile>>

    @Query("SELECT * FROM patient_treatment_categories WHERE patientId = :patientId ORDER BY category")
    fun patientTreatmentCategories(patientId: Int): Flow<List<PatientTreatmentCategory>>

    @Query("SELECT * FROM patient_treatment_categories ORDER BY category")
    fun allPatientTreatmentCategories(): Flow<List<PatientTreatmentCategory>>

    @Query("SELECT DISTINCT p.* FROM patients p INNER JOIN patient_treatment_categories c ON c.patientId = p.id WHERE c.category = :category ORDER BY p.name COLLATE NOCASE")
    fun patientsByTreatmentCategory(category: String): Flow<List<Patient>>

    @Query("SELECT * FROM invoice_items WHERE invoiceId = :invoiceId ORDER BY id")
    fun invoiceLineItems(invoiceId: Int): Flow<List<InvoiceLineItem>>

    @Query("SELECT * FROM patient_media WHERE patientId = :patientId ORDER BY addedAt DESC")
    fun patientMedia(patientId: Int): Flow<List<PatientMedia>>

    @Query("SELECT * FROM patient_assignments WHERE dentistId = :dentistId ORDER BY assignedAt DESC")
    fun patientsAssignedToDentist(dentistId: String): Flow<List<PatientAssignment>>

    @Query("SELECT * FROM sync_queue WHERE status = 'PENDING' ORDER BY createdAt")
    fun pendingSyncOperations(): Flow<List<SyncQueueItem>>
}

@Database(
    entities = [Patient::class, PatientCodeSequence::class, Appointment::class, Payment::class, Invoice::class, Treatment::class, PatientAttachment::class, OdontogramEntry::class, DentistProfile::class, PatientTreatmentCategory::class, InvoiceLineItem::class, PatientMedia::class, PatientAssignment::class, AuditEvent::class, SyncQueueItem::class],
    version = 8,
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
                db.execSQL("CREATE TABLE IF NOT EXISTS dentists (dentistId TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, email TEXT NOT NULL, role TEXT NOT NULL, isActive INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS patient_treatment_categories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, patientId INTEGER NOT NULL, category TEXT NOT NULL, status TEXT NOT NULL, responsibleDentistId TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, FOREIGN KEY(patientId) REFERENCES patients(id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_patient_treatment_categories_patientId ON patient_treatment_categories(patientId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_patient_treatment_categories_patientId_category ON patient_treatment_categories(patientId, category)")
                db.execSQL("CREATE TABLE IF NOT EXISTS invoice_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, invoiceId INTEGER NOT NULL, description TEXT NOT NULL, treatmentDate TEXT NOT NULL, toothReference TEXT, status TEXT NOT NULL, amount TEXT NOT NULL, currency TEXT NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(invoiceId) REFERENCES invoices(id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_invoice_items_invoiceId ON invoice_items(invoiceId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS patient_media (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, patientId INTEGER NOT NULL, uri TEXT NOT NULL, mimeType TEXT NOT NULL, category TEXT NOT NULL, notes TEXT NOT NULL, addedAt INTEGER NOT NULL, relatedAppointmentId INTEGER, relatedTreatmentId INTEGER, FOREIGN KEY(patientId) REFERENCES patients(id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_patient_media_patientId ON patient_media(patientId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS patient_assignments (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, patientId INTEGER NOT NULL, dentistId TEXT NOT NULL, assignedAt INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_patient_assignments_patientId_dentistId ON patient_assignments(patientId, dentistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_patient_assignments_dentistId ON patient_assignments(dentistId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS audit_events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, actorDentistId TEXT, entityType TEXT NOT NULL, entityId TEXT NOT NULL, action TEXT NOT NULL, occurredAt INTEGER NOT NULL, details TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_audit_events_entityType_entityId ON audit_events(entityType, entityId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_audit_events_occurredAt ON audit_events(occurredAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_queue (operationId TEXT NOT NULL PRIMARY KEY, entityType TEXT NOT NULL, entityId TEXT NOT NULL, operationType TEXT NOT NULL, payloadJson TEXT NOT NULL, createdAt INTEGER NOT NULL, retryCount INTEGER NOT NULL, status TEXT NOT NULL, lastError TEXT)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_queue_status_createdAt ON sync_queue(status, createdAt)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS patient_code_sequence (id INTEGER NOT NULL PRIMARY KEY, lastCode TEXT NOT NULL)")
                db.execSQL("INSERT INTO patient_code_sequence (id, lastCode) SELECT 1, COALESCE(MAX(code), 'A0000') FROM patients WHERE length(code) = 5 AND code GLOB '[A-Z][0-9][0-9][0-9][0-9]'")
            }
        }

        @Volatile private var INSTANCE: ClinicDatabase? = null

        fun get(context: Context): ClinicDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ClinicDatabase::class.java,
                    "dental_clinic_manager.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8).build().also { INSTANCE = it }
            }
    }
}
