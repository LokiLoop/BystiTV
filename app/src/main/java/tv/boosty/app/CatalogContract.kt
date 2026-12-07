package tv.boosty.app

/**
 * Intent contract shared by the Compose catalog screens.
 *
 * Kept separate from Activities so the migrated UI no longer depends on
 * the legacy View-based CatalogActivity.
 */
object CatalogContract {
    const val EXTRA_MODE = "tv.boosty.app.extra.CATALOG_MODE"
    const val EXTRA_CREATOR_BLOG = "tv.boosty.app.extra.CREATOR_BLOG"
    const val EXTRA_CREATOR_NAME = "tv.boosty.app.extra.CREATOR_NAME"
    const val EXTRA_TAG_ID = "tv.boosty.app.extra.TAG_ID"
    const val EXTRA_TAG_TITLE = "tv.boosty.app.extra.TAG_TITLE"
}
