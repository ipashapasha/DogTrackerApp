package com.example.dogtracker.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.ProcedureType

/** Built-ins are named from resources so the name follows the app language; custom ones use their own name. */
@Composable
@ReadOnlyComposable
fun procedureName(type: ProcedureType): String = when (type.builtIn) {
    BuiltInProcedure.FLEA_TICK -> stringResource(R.string.procedure_flea_tick)
    BuiltInProcedure.DEWORM -> stringResource(R.string.procedure_deworm)
    BuiltInProcedure.VACCINE -> stringResource(R.string.procedure_vaccine)
    BuiltInProcedure.NAILS -> stringResource(R.string.procedure_nails)
    BuiltInProcedure.BATH -> stringResource(R.string.procedure_bath)
    null -> type.name.orEmpty()
}

@DrawableRes
fun procedureIcon(type: ProcedureType): Int = when (type.builtIn) {
    BuiltInProcedure.FLEA_TICK -> R.drawable.ic_flea_tick
    BuiltInProcedure.DEWORM -> R.drawable.ic_deworm
    BuiltInProcedure.VACCINE -> R.drawable.ic_vaccine
    BuiltInProcedure.NAILS -> R.drawable.ic_nails
    BuiltInProcedure.BATH -> R.drawable.ic_bath
    null -> R.drawable.ic_procedure
}
