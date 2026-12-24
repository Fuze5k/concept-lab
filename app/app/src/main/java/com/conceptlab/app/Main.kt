package com.conceptlab.app

import com.conceptlab.app.lock.LockStage
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope

/** Version 2, gate: only the lock, standing in the room. The panel version (HomeStage) is still here but is not opened. */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage {
            PicoTheme {
                LockStage()
            }
        }
    }
