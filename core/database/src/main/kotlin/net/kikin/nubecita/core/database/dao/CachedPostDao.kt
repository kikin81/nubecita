package net.kikin.nubecita.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import net.kikin.nubecita.core.database.model.CachedPostEntity

/**
 * How many URIs [CachedPostDao.byUris] binds in one statement.
 *
 * Android 11 and older ship a SQLite that allows 999 bound variables per
 * statement, and the lookup binds the account as well. 900 leaves room for
 * that and for a further filter without revisiting this number.
 */
internal const val CACHED_POST_URIS_PER_STATEMENT = 900

/**
 * DAO for the `cached_post` table — the one store for post content, keyed by
 * `(accountDid, uri)`.
 *
 * Writes are `@Upsert` because the same post legitimately arrives more than
 * once: as a timeline entry on one page and as another entry's reply context on
 * another. Upsert is what makes "stored once" true rather than aspirational —
 * the later arrival refreshes the row instead of conflicting with it or
 * creating a second copy.
 *
 * Eviction is reference-aware, which is why it does not live in
 * [FeedPostDao.trimToCap]: a context post holds no position in any partition,
 * so position arithmetic cannot see it. [deleteUnreferenced] deletes rows that
 * no feed-partition row points at. Once the grouped projection table lands it
 * joins that NOT EXISTS clause, so a post kept alive only by a cluster's
 * context is not evicted from under it.
 */
@Dao
interface CachedPostDao {
    @Upsert
    suspend fun upsert(posts: List<CachedPostEntity>)

    @Query("SELECT * FROM cached_post WHERE account_did = :accountDid AND uri = :uri")
    suspend fun byUri(
        accountDid: String,
        uri: String,
    ): CachedPostEntity?

    /**
     * The stored posts among [uris], in no particular order.
     *
     * [uris] can be any length. SQLite refuses a statement with too many bound
     * variables (999 on Android 11 and older, 32,766 from Android 12), and a
     * feed's whole partition is looked up through here, so a long list is
     * split into statements of [CACHED_POST_URIS_PER_STATEMENT]. A list that
     * fits in one statement, which is every page on the scroll path, is still
     * one query, and an empty list is none.
     *
     * The statements are not wrapped in a transaction of their own: a caller
     * that needs the rows to agree with other reads already runs inside one.
     */
    suspend fun byUris(
        accountDid: String,
        uris: List<String>,
    ): List<CachedPostEntity> {
        // Nothing to look up: a page of only a seam row, or a thread with no bodies.
        if (uris.isEmpty()) return emptyList()
        if (uris.size <= CACHED_POST_URIS_PER_STATEMENT) return byUrisInOneStatement(accountDid, uris)
        // Distinct first: a URI split across two statements would come back twice.
        return uris
            .distinct()
            .chunked(CACHED_POST_URIS_PER_STATEMENT)
            .flatMap { byUrisInOneStatement(accountDid, it) }
    }

    /**
     * One `IN (…)` statement binding every URI. Call [byUris] instead: this
     * throws `too many SQL variables` past SQLite's limit.
     */
    @Query("SELECT * FROM cached_post WHERE account_did = :accountDid AND uri IN (:uris)")
    suspend fun byUrisInOneStatement(
        accountDid: String,
        uris: List<String>,
    ): List<CachedPostEntity>

    @Query("SELECT COUNT(*) FROM cached_post WHERE account_did = :accountDid")
    suspend fun countForAccount(accountDid: String): Int

    /**
     * Deletes this account's posts that no feed-partition row, grouped-projection
     * row or post-detail thread snapshot references.
     *
     * Scoped to one account so a sign-out or an eviction pass on one identity
     * cannot reach another's rows.
     */
    @Query(
        "DELETE FROM cached_post " +
            "WHERE account_did = :accountDid " +
            "AND NOT EXISTS (" +
            "SELECT 1 FROM feed_post " +
            "WHERE feed_post.account_did = cached_post.account_did " +
            "AND feed_post.uri = cached_post.uri) " +
            "AND NOT EXISTS (" +
            "SELECT 1 FROM feed_item_member " +
            "WHERE feed_item_member.account_did = cached_post.account_did " +
            "AND feed_item_member.uri = cached_post.uri) " +
            "AND NOT EXISTS (" +
            "SELECT 1 FROM thread_snapshot_item " +
            "WHERE thread_snapshot_item.account_did = cached_post.account_did " +
            "AND thread_snapshot_item.post_uri = cached_post.uri)",
    )
    suspend fun deleteUnreferenced(accountDid: String)

    /**
     * Turns a stored post into a tombstone, keeping the row and nothing else.
     *
     * The row stays because other items can still name it as context, and that
     * is how they learn it is gone. The content goes because it was deleted: it
     * should not stay readable on disk. A post that was never stored is a
     * no-op, since nothing refers to it.
     */
    @Query(
        "UPDATE cached_post " +
            "SET cid = NULL, author_did = NULL, indexed_at = NULL, text = NULL, " +
            "post_blob = NULL, unavailable = :reason " +
            "WHERE account_did = :accountDid AND uri = :uri",
    )
    suspend fun markUnavailable(
        accountDid: String,
        uri: String,
        reason: String,
    )

    @Query("DELETE FROM cached_post WHERE account_did = :accountDid")
    suspend fun clearAccount(accountDid: String)
}
