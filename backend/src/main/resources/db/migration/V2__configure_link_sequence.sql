-- Configure the existing short_links ID sequence.
-- Preserve previously allocated IDs and existing link records.

SELECT setval(
    'short_links_id_seq'::regclass,
    GREATEST(
        999999,
        (SELECT last_value FROM short_links_id_seq),
        COALESCE((SELECT MAX(id) FROM short_links), 0)
    ),
    TRUE
);