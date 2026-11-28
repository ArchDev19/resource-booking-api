-- btree_gist lets a single GiST exclusion constraint combine equality on a scalar column
-- (resource_id) with range overlap on a time range. It is the database-level guarantee
-- that two active bookings for the same resource can never overlap (see ADR-0002).
-- btree_gist is a "trusted" extension (PostgreSQL 13+), so the database owner can create it.
CREATE EXTENSION IF NOT EXISTS btree_gist;
