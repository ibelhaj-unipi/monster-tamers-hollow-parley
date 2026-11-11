-- PROPOSAL — NOT APPROVED CATALOGUE CONTENT.
-- Ten species with distinct Force / Cunning / Empathy distributions.
-- Names and statistics follow the coordinator v1.0 baseline so the proposal
-- can be accepted or replaced before the first shared migration.
-- image_reference is a file name only. This migration stores no image bytes.
-- Habitat and trait columns are intentionally absent until that model is confirmed.

INSERT INTO collection_service.species
    (id, name, description, image_reference, force, cunning, empathy, rarity)
VALUES
    ('10000000-0000-4000-8000-000000000001', 'Mossgrum',
        'A marsh mound that meets pressure without giving way.', 'catalogue/mossgrum.png', 6, 2, 4, 'COMMON'),
    ('10000000-0000-4000-8000-000000000002', 'Quillwick',
        'A canopy scribbler that answers a claim by turning it around.', 'catalogue/quillwick.png', 2, 6, 4, 'COMMON'),
    ('10000000-0000-4000-8000-000000000003', 'Glimmoth',
        'A cavern light that draws a discussion toward feeling.', 'catalogue/glimmoth.png', 2, 4, 7, 'COMMON'),
    ('10000000-0000-4000-8000-000000000004', 'Dunekit',
        'A dune runner that keeps pace with whoever stands beside it.', 'catalogue/dunekit.png', 5, 5, 3, 'COMMON'),
    ('10000000-0000-4000-8000-000000000005', 'Cragmaw',
        'A cliff jaw that sets the terms when it speaks first.', 'catalogue/cragmaw.png', 8, 3, 2, 'UNCOMMON'),
    ('10000000-0000-4000-8000-000000000006', 'Thrumlark',
        'A cliff singer that steers a bargain toward trust.', 'catalogue/thrumlark.png', 3, 7, 5, 'UNCOMMON'),
    ('10000000-0000-4000-8000-000000000007', 'Bogwhisper',
        'A marsh voice that grows stronger in familiar company.', 'catalogue/bogwhisper.png', 2, 5, 8, 'UNCOMMON'),
    ('10000000-0000-4000-8000-000000000008', 'Veilfang',
        'A canopy stalker that slips past a straight answer.', 'catalogue/veilfang.png', 7, 6, 3, 'RARE'),
    ('10000000-0000-4000-8000-000000000009', 'Hollowstag',
        'A cavern stag whose first word carries the whole clearing.', 'catalogue/hollowstag.png', 6, 4, 8, 'RARE'),
    ('10000000-0000-4000-8000-00000000000a', 'Saltwyrm',
        'A dune wyrm that holds its ground after the talk turns hard.', 'catalogue/saltwyrm.png', 9, 5, 4, 'RARE');
