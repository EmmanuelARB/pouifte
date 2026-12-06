package app.pouifte.data

import app.pouifte.domain.trip.Geocoded
import kotlinx.coroutines.flow.Flow

/** Trips of one profile: Room rows + per-trip files (validated data model). */
class TripRepository(
    private val tripDao: TripDao,
    val files: TripFiles,
) {
    fun observeForProfile(profileId: Long): Flow<List<TripEntity>> = tripDao.observeForProfile(profileId)

    suspend fun createDraft(profileId: Long, start: Geocoded, end: Geocoded): Long {
        val name = "${start.label} → ${end.label}"
        return tripDao.insert(
            TripEntity(
                profileId = profileId,
                name = name,
                status = TripStatus.DRAFT.name,
                startLabel = start.label,
                endLabel = end.label,
                router = "ors:cycling-road",
                totalDistanceM = 0.0,
                totalAscentM = 0.0,
                progressM = 0.0,
                mapBuild = null,
                frozenAtMs = null,
                finishedAtMs = null,
                createdAtMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun get(id: Long): TripEntity? = tripDao.getById(id)

    suspend fun updateStatus(id: Long, status: TripStatus) = tripDao.updateStatus(id, status.name)

    suspend fun setPrepared(id: Long, distanceM: Double, ascentM: Double, mapBuild: String) {
        val trip = tripDao.getById(id) ?: return
        tripDao.update(
            trip.copy(
                status = TripStatus.READY.name,
                totalDistanceM = distanceM,
                totalAscentM = ascentM,
                mapBuild = mapBuild,
            )
        )
    }

    /** DB row first; the trip's files go with it (they are recreated at preparation). */
    suspend fun delete(trip: TripEntity) {
        tripDao.delete(trip.id)
        files.delete(trip.id)
    }
}
