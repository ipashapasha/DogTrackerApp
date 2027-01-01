package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.EventDao
import com.example.dogtracker.data.db.ProcedureTypeDao
import com.example.dogtracker.parser.CustomProcedure
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ParserContext
import com.example.dogtracker.parser.ParserDictionary
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Gathers what the parser needs from the database: custom procedures, known drugs, the last weight. */
class ParserContextRepository(
    private val dogRepository: DogRepository,
    private val procedureTypeDao: ProcedureTypeDao,
    private val eventDao: EventDao,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) {
    suspend fun context(lang: Lang, expectProfile: Boolean = false): ParserContext {
        val dogId = dogRepository.currentDogId()
        val customProcedures = procedureTypeDao.observeAll(dogId).first()
            .filter { it.builtIn == null }
            .map { type ->
                val words = type.keywords.ifEmpty { listOfNotNull(type.name) }
                CustomProcedure(type.id, words.map(ParserDictionary::normalize))
            }
        // A drug becomes known once a record with it is saved, so there's no separate dictionary table.
        val drugs = eventDao.distinctDrugs(dogId).map(ParserDictionary::normalize).toSet()
        return ParserContext(
            now = ZonedDateTime.ofInstant(now(), zone()),
            lang = lang,
            lastWeightGrams = eventDao.observeLatestWeight(dogId).first()?.weightGrams,
            dictionary = ParserDictionary(customProcedures, drugs),
            expectProfile = expectProfile,
        )
    }
}
