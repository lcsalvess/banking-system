-- Preserve the original schema resolution for historical migrations.
-- V1-V34 rely on public as the first schema in the search path.
-- V35 moves application objects to dovaryn_core.
-- New migrations must explicitly qualify objects with dovaryn_core.

SET search_path TO public, dovaryn_core;
