package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class ProjectRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing cloud projects.")

    fun observeProjects(userId: String): Flow<List<AppProject>> = flow {
        val path = "users/$userId/projects"
        emitAll(
            db.collection("users").document(userId).collection("projects")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AppProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createProject(
        userId: String,
        platform: TargetPlatform,
        prompt: String,
        generated: GeneratedAppPayload,
        scaffold: MobileScaffold,
        chatHistory: List<ChatEntry>
    ): Result<String> {
        val projectId = "proj_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val docPath = "users/$userId/projects/$projectId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }

            val boundedName = generated.name.trim().ifBlank { "Untitled App" }.take(120)
            val boundedSummary = generated.summary.trim().take(500)
            val boundedPrompt = prompt.trim().ifBlank { boundedName }.take(4000)
            val boundedHtml = generated.indexHtml.take(150_000)
            require(boundedHtml.isNotBlank()) { "Generated HTML cannot be empty." }

            val payload = mapOf(
                "userId" to uid,
                "name" to boundedName,
                "summary" to boundedSummary,
                "platform" to platform.id,
                "prompt" to boundedPrompt,
                "indexHtml" to boundedHtml,
                "stylesCss" to generated.stylesCss.take(100_000),
                "appJs" to generated.appJs.take(150_000),
                "packageJson" to scaffold.packageJson.take(20_000),
                "capacitorConfig" to scaffold.capacitorConfig.take(10_000),
                "androidWorkflow" to scaffold.androidWorkflow.take(15_000),
                "iosWorkflow" to scaffold.iosWorkflow.take(15_000),
                "chatHistory" to chatHistory.takeLast(100).map {
                    mapOf("role" to it.role.take(20), "text" to it.text.take(4000))
                },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .set(payload)
                .await()

            Result.success(projectId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProject(
        userId: String,
        projectId: String,
        platform: TargetPlatform,
        generated: GeneratedAppPayload,
        scaffold: MobileScaffold,
        chatHistory: List<ChatEntry>
    ): Result<Unit> {
        val docPath = "users/$userId/projects/$projectId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(projectId.isNotBlank()) { "Project ID must not be blank." }

            val boundedName = generated.name.trim().ifBlank { "Untitled App" }.take(120)
            val boundedHtml = generated.indexHtml.take(150_000)
            require(boundedHtml.isNotBlank()) { "Generated HTML cannot be empty." }

            val updates = mapOf(
                "name" to boundedName,
                "summary" to generated.summary.trim().take(500),
                "platform" to platform.id,
                "indexHtml" to boundedHtml,
                "stylesCss" to generated.stylesCss.take(100_000),
                "appJs" to generated.appJs.take(150_000),
                "packageJson" to scaffold.packageJson.take(20_000),
                "capacitorConfig" to scaffold.capacitorConfig.take(10_000),
                "androidWorkflow" to scaffold.androidWorkflow.take(15_000),
                "iosWorkflow" to scaffold.iosWorkflow.take(15_000),
                "chatHistory" to chatHistory.takeLast(100).map {
                    mapOf("role" to it.role.take(20), "text" to it.text.take(4000))
                },
                "updatedAt" to FieldValue.serverTimestamp()
            )

            db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .update(updates)
                .await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(userId: String, projectId: String): Result<Unit> {
        val docPath = "users/$userId/projects/$projectId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
            require(projectId.isNotBlank()) { "Project ID must not be blank." }

            db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .delete()
                .await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
