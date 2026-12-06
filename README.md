# Agenda

Tasks, your own events and your phone's calendars in one place, with reminders and check-ins
on unfinished tasks, and widgets made to sit on [Pane](https://github.com/xrenold/lawnchair) as tiles.

## Branches

- `dev`: day-to-day work. Never builds.
- `main`: builds. Merging into it builds the debug APK and publishes it to the rolling
  `agenda-latest` release (signed with the fixed key in `ci/`, so each build installs over the last).
