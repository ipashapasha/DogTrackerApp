package com.example.dogtracker.ui.components

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.ProcedureType

@StringRes
fun builtInProcedureName(procedure: BuiltInProcedure): Int = when (procedure) {
    BuiltInProcedure.FLEA_TICK -> R.string.procedure_flea_tick
    BuiltInProcedure.DEWORM -> R.string.procedure_deworm
    BuiltInProcedure.VACCINE -> R.string.procedure_vaccine
    BuiltInProcedure.NAILS -> R.string.procedure_nails
    BuiltInProcedure.BATH -> R.string.procedure_bath
}

/** Built-ins are named from resources so the name follows the app language; custom ones use their own name. */
@Composable
@ReadOnlyComposable
fun procedureName(type: ProcedureType): String =
    type.builtIn?.let { stringResource(builtInProcedureName(it)) } ?: type.name.orEmpty()

/** Same as the composable version, for notifications and other non-UI code. */
fun procedureName(context: Context, type: ProcedureType): String =
    type.builtIn?.let { context.getString(builtInProcedureName(it)) } ?: type.name.orEmpty()

@DrawableRes
fun procedureIcon(type: ProcedureType): Int = when (type.builtIn) {
    BuiltInProcedure.FLEA_TICK -> R.drawable.ic_flea_tick
    BuiltInProcedure.DEWORM -> R.drawable.ic_deworm
    BuiltInProcedure.VACCINE -> R.drawable.ic_vaccine
    BuiltInProcedure.NAILS -> R.drawable.ic_nails
    BuiltInProcedure.BATH -> R.drawable.ic_bath
    null -> R.drawable.ic_procedure
}
