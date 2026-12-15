package net.kikin.nubecita.core.database.model

import androidx.room.ColumnInfo

/**
 * Names one of an account's feed partitions — the `(feed_type, feed_uri)` half
 * of the `(account_did, feed_type, feed_uri)` triple every cache table is keyed
 * by.
 *
 * A query result, not an entity: it exists for the queries that answer "which
 * partitions", where the caller already holds the account.
 */
data class FeedPartitionRef(
    @ColumnInfo(name = "feed_type") val feedType: String,
    @ColumnInfo(name = "feed_uri") val feedUri: String,
)
