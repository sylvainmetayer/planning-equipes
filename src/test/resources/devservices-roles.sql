-- Run once by the dev services container, as its superuser, before Flyway: the
-- group role V194 grants to, and the limited login the application runs as in
-- the tests. V194 creates the group only if it is absent. Its password is its name:
-- a throwaway container, and no password literal for a secret scanner to flag.
CREATE ROLE planning_application NOLOGIN;
CREATE ROLE planning_app LOGIN PASSWORD 'planning_app' IN ROLE planning_application;
