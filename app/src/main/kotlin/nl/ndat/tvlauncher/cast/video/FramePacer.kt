package nl.ndat.tvlauncher.cast.video

/**
 * Lissage de l'affichage : le Wi-Fi livre souvent les images par à-coups (deux d'un coup, puis un trou).
 * Plutôt que d'afficher chaque image dès son arrivée, on la programme à intervalle régulier,
 * avec une petite réserve ([minDelayNs]) pour absorber ces à-coups.
 *
 * Toutes les heures sont en nanosecondes, sur l'horloge de System.nanoTime()
 * (celle qu'attend MediaCodec.releaseOutputBuffer(index, renderTimestampNs)).
 */
class FramePacer(
    private val minDelayNs: Long = 50_000_000L,  // réserve visée : 50 ms
    private val maxDelayNs: Long = 200_000_000L, // au-delà, on saute des images pour rattraper
) {
    private companion object {
        const val WINDOW = 30                      // rythme mesuré sur les 30 dernières images
        const val DEFAULT_INTERVAL_NS = 33_333_333.0
        const val CORRECTION = 0.1                 // part de l'écart à la réserve visée corrigée à chaque image
    }

    private val arrivals = LongArray(WINDOW)
    private var count = 0
    private var lastSlotNs = -1L

    /** Retard moyen ajouté par le lissage, en millisecondes. */
    var averageDelayMs = 0f
        private set

    fun reset() {
        count = 0
        lastSlotNs = -1L
    }

    /** Intervalle moyen entre deux images du PC (33 ms à 30 i/s, 17 ms à 60 i/s). */
    private fun intervalNs(): Double {
        val n = minOf(count, WINDOW)
        if (n < 2) return DEFAULT_INTERVAL_NS
        val newest = arrivals[(count - 1) % WINDOW]
        val oldest = arrivals[(count - n) % WINDOW]
        // Durée / nombre d'images : insensible aux paires et aux trous, contrairement à un écart image par image
        return ((newest - oldest).toDouble() / (n - 1)).coerceIn(5_000_000.0, 100_000_000.0)
    }

    /**
     * Renvoie l'instant où afficher l'image arrivée à [arrivalNs],
     * ou -1 s'il faut la sauter (trop de retard après une coupure suivie d'une rafale).
     */
    fun schedule(arrivalNs: Long): Long {
        arrivals[count % WINDOW] = arrivalNs
        count++

        val interval = intervalNs()
        val target = arrivalNs + minDelayNs
        val slot = when {
            // Première image, ou flux en avance sur le rythme prévu (après un trou) : on repart de la réserve visée
            lastSlotNs < 0 || lastSlotNs + interval < arrivalNs -> target
            else -> {
                val ideal = lastSlotNs + interval
                // Retard accumulé trop grand même en accélérant : sauter cette image
                if (lastSlotNs + interval / 2 - arrivalNs > maxDelayNs) return -1L
                // Rythme régulier, avec une petite correction vers la réserve visée ;
                // jamais plus de 2 fois plus vite, et jamais en arrière
                (ideal - (ideal - target) * CORRECTION).toLong()
                    .coerceAtLeast(lastSlotNs + (interval / 2).toLong())
                    .coerceAtLeast(arrivalNs)
            }
        }
        lastSlotNs = slot
        averageDelayMs += ((slot - arrivalNs) / 1_000_000f - averageDelayMs) * 0.1f
        return slot
    }
}
