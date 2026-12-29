# Spec Delta

## ADDED Requirements

### Requirement: A publication carries its platform and a few subscribers

`PublicationUi` MUST carry `subscribers`, a list of `AuthorUi` that is empty by default, and `platform`, the name of the service it is published with, null by default.

#### Scenario: Neither is known

- **WHEN** code constructs `PublicationUi` without them
- **THEN** it compiles, `subscribers` is empty and `platform` is null
