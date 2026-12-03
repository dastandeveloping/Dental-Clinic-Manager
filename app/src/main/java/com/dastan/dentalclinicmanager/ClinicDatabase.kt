
package com.dastan.dentalclinicmanager

import android.content.Context
import androidx.room.*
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
    val notes: String = "",
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false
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

@Entity(
    tableName = "invoice_services",
    indices = [Index(value = ["invoiceId"])]
)
data class InvoiceService(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val invoiceId: Int,
    val description: String,
    val date: String,
    @ColumnInfo(defaultValue = "''") val toothNumber: String = "",
    @ColumnInfo(defaultValue = "'Planned'") val status: String = "Planned",
    val price: String,
    @ColumnInfo(defaultValue = "''") val note: String = ""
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

@Dao
interface ClinicDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addPatient(item: Patient)

    @Update
    suspend fun updatePatient(item: Patient)

    @Query("UPDATE patients SET archived = 1 WHERE id = :itemId")
    suspend fun archivePatient(itemId: Int)

    @Query("UPDATE patients SET archived = 0 WHERE id = :itemId")
    suspend fun restorePatient(itemId: Int)

    @Query("UPDATE appointments SET patientName = :newName WHERE patientCode = :patientCode")
    suspend fun updateAppointmentPatientName(patientCode: String, newName: String)

    @Query("UPDATE invoices SET patientName = :newName WHERE patientCode = :patientCode")
    suspend fun updateInvoicePatientName(patientCode: String, newName: String)

    @Transaction
    suspend fun updatePatientNameReferences(
        patientCode: String,
        oldName: String,
        newName: String
    ) {
        updateAppointmentPatientName(patientCode, newName)
        updateInvoicePatientName(patientCode, newName)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addAppointment(item: Appointment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addPayment(item: Payment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoice(item: Invoice): Long

    @Update
    suspend fun updateInvoice(item: Invoice)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoiceService(item: InvoiceService): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addInvoiceServices(items: List<InvoiceService>)

    @Update
    suspend fun updateInvoiceService(item: InvoiceService)

    @Query("DELETE FROM invoice_services WHERE id = :serviceId")
    suspend fun deleteInvoiceService(serviceId: Int)

    @Query("SELECT * FROM invoice_services WHERE invoiceId = :invoiceId ORDER BY id ASC")
    fun invoiceServices(invoiceId: Int): Flow<List<InvoiceService>>

    @Query("SELECT * FROM invoice_services WHERE invoiceId = :invoiceId ORDER BY id ASC")
    suspend fun getInvoiceServices(invoiceId: Int): List<InvoiceService>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addTreatment(item: Treatment)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addAttachment(item: PatientAttachment)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOdontogramEntry(item: OdontogramEntry)

    @Query("DELETE FROM odontogram_entries WHERE patientCode = :patientCode AND toothNumber = :toothNumber AND surface = :surface")
    suspend fun clearOdontogramSurface(
        patientCode: String,
        toothNumber: String,
        surface: String
    )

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
}

@Database(
    entities = [
        Patient::class,
        Appointment::class,
        Payment::class,
        Invoice::class,
        InvoiceService::class,
        Treatment::class,
        PatientAttachment::class,
        OdontogramEntry::class
    ],
    version = 8,
    exportSchema = false
)
abstract class ClinicDatabase : RoomDatabase() {
    abstract fun clinicDao(): ClinicDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS patient_attachments (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "patientCode TEXT NOT NULL, displayName TEXT NOT NULL, " +
                        "uri TEXT NOT NULL, mimeType TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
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
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS odontogram_entries (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "patientCode TEXT NOT NULL, toothNumber TEXT NOT NULL, " +
                        "surface TEXT NOT NULL, condition TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL)"
                )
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
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS invoices (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "invoiceNumber TEXT NOT NULL, patientName TEXT NOT NULL, " +
                        "patientCode TEXT NOT NULL, serviceDescription TEXT NOT NULL, " +
                        "totalAmount TEXT NOT NULL, currency TEXT NOT NULL DEFAULT 'IQD', " +
                        "date TEXT NOT NULL, note TEXT NOT NULL DEFAULT '', " +
                        "finalized INTEGER NOT NULL DEFAULT 1)"
                )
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
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS invoice_services (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "invoiceId INTEGER NOT NULL, " +
                        "description TEXT NOT NULL, " +
                        "date TEXT NOT NULL, " +
                        "toothNumber TEXT NOT NULL DEFAULT '', " +
                        "status TEXT NOT NULL DEFAULT 'Planned', " +
                        "price TEXT NOT NULL, " +
                        "note TEXT NOT NULL DEFAULT '')"
                )

                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_invoice_services_invoiceId " +
                        "ON invoice_services(invoiceId)"
                )

                // Preserve every existing invoice as its first service.
                db.execSQL(
                    "INSERT INTO invoice_services " +
                        "(invoiceId, description, date, toothNumber, status, price, note) " +
                        "SELECT id, serviceDescription, date, '', " +
                        "CASE WHEN finalized = 1 THEN 'Completed' ELSE 'Planned' END, " +
                        "totalAmount, note FROM invoices"
                )
            }
        }

        @Volatile
        private var INSTANCE: ClinicDatabase? = null

        fun get(context: Context): ClinicDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ClinicDatabase::class.java,
                    "dental_clinic_manager.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8
                    )
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
