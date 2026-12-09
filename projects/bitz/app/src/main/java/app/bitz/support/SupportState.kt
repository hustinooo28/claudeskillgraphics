package app.bitz.support

/** The optional one-time "Support Bitz" purchase. Nothing in Bitz is locked behind it. */
sealed interface SupportState {
    /** Not offered in this version (GitHub download) or Play isn't available on the phone. */
    data object Unavailable : SupportState
    data object Loading : SupportState
    /** [price] is Play's own localized price, e.g. "₱49.00". */
    data class Ready(val price: String) : SupportState
    /** Paid with a method that settles later (e.g. over the counter). */
    data object Pending : SupportState
    data object Thanks : SupportState
    data class Failed(val message: String) : SupportState
}
