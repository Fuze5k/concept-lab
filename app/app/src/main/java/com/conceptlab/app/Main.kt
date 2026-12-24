package com.conceptlab.app

import com.conceptlab.app.room.RoomStage
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope

/** The room version. The panel version (HomeStage) is still here but is not opened. */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage {
            PicoTheme {
                RoomStage()
            }
        }
    }
