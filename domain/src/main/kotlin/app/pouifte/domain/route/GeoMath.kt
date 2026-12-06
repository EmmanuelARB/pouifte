package app.pouifte.domain.route

/** A geographic point on the WGS84 ellipsoid, treated as spherical by [distanceM]/[bearingDeg]. */
data class GeoPoint(val lat: Double, val lon: Double)

/** Mean Earth radius in metres used for all spherical approximations. */
private const val EARTH_RADIUS_M = 6_371_008.8

/** Haversine great-circle distance between [a] and [b], in metres. */
fun distanceM(a: GeoPoint, b: GeoPoint): Double {
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(b.lon - a.lon)
    val sinHalfLat = Math.sin(dLat / 2)
    val sinHalfLon = Math.sin(dLon / 2)
    val h = sinHalfLat * sinHalfLat + Math.cos(lat1) * Math.cos(lat2) * sinHalfLon * sinHalfLon
    return 2 * EARTH_RADIUS_M * Math.asin(Math.sqrt(h))
}

/**
 * Initial bearing from [a] to [b], in degrees in [0, 360), clockwise from north.
 * The two points must not be identical (atan2 would be undefined); identical points yield 0.
 */
fun bearingDeg(a: GeoPoint, b: GeoPoint): Double {
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val y = Math.sin(dLon) * Math.cos(lat2)
    val x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon)
    val deg = Math.toDegrees(Math.atan2(y, x))
    return (deg + 360.0) % 360.0
}
