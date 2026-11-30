package com.hos.rushdpatients.domain.sort

import kotlinx.serialization.Serializable

@Serializable
enum class SortField {
    GENDER,
    DIAGNOSIS,
    DAYS_OF_ADMITTANCE,
    NAME,
    SUPERVISOR
}

@Serializable
enum class SortDirection {
    ASC,
    DESC
}

@Serializable
data class SortLevel(
    val field: SortField,
    val direction: SortDirection = SortDirection.ASC
)

@Serializable
data class SortSpec(
    val levels: List<SortLevel> = emptyList()
) {
    val isEmpty: Boolean get() = levels.isEmpty()

    companion object {
        val WORKBOOK: SortSpec = SortSpec(listOf(
            SortLevel(SortField.GENDER, SortDirection.DESC),
            SortLevel(SortField.DIAGNOSIS),
            SortLevel(SortField.DAYS_OF_ADMITTANCE, SortDirection.DESC),
            SortLevel(SortField.NAME)
        ))
        val SUPERVISOR: SortSpec = SortSpec(
            listOf(SortLevel(SortField.SUPERVISOR), SortLevel(SortField.GENDER), SortLevel(SortField.NAME))
        )
        val DEFAULT: SortSpec = SortSpec(listOf(
            SortLevel(SortField.GENDER, SortDirection.DESC),
            SortLevel(SortField.NAME),
            SortLevel(SortField.DIAGNOSIS)
        ))

        val EMPTY: SortSpec = SortSpec(emptyList())
    }
}
