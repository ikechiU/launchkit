-- The container's own user is a superuser, which row-level security never applies to.
CREATE ROLE launchkit LOGIN PASSWORD 'launchkit';
CREATE DATABASE launchkit OWNER launchkit;
