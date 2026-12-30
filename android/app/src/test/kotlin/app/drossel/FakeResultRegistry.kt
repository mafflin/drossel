package app.drossel

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat

/** Stands in for a screen of Android that the app opens, and answers right away. */
class FakeResultRegistry(
    private val code: Int,
    private val data: Intent?,
    private val exists: Boolean = true,
) : ActivityResultRegistry(), ActivityResultRegistryOwner {
    override val activityResultRegistry
        get() = this

    override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
    ) {
        if (!exists) throw ActivityNotFoundException()
        dispatchResult(requestCode, code, data)
    }
}
