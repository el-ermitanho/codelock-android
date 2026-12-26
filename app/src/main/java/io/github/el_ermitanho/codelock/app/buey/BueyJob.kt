package io.github.el_ermitanho.codelock.app.buey

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dagger.hilt.android.AndroidEntryPoint
import io.github.el_ermitanho.codelock.app.di.ApplicationScope
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Cada hora, con Wi-Fi, envía lo que respondiste fuera de la casa. */
@AndroidEntryPoint
class BueyJob : JobService() {
    @Inject lateinit var sync: BueySync

    @Inject
    @field:ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            try {
                sync.sync()
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    companion object {
        private const val ID = 501
        private const val EVERY_MS = 60 * 60_000L

        /** Lo programa o lo quita. Sigue después de reiniciar el celular. */
        fun schedule(context: Context, on: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return
            if (!on) { jobs.cancel(ID); return }
            if (jobs.getPendingJob(ID) != null) return
            jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, BueyJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setPeriodic(EVERY_MS)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
