# Spec Delta

## ADDED Requirements

### Requirement: A live status can be reported

The report flow SHALL accept a live status, identified by its record URI and CID, as a subject, SHALL offer the reasons offered for a post, and SHALL submit the report against that record. It SHALL name the subject as a live status and SHALL NOT fetch a preview for it.

#### Scenario: Submitting
- **WHEN** a reader picks a reason for a live status and submits
- **THEN** a report SHALL be created whose subject is that status record

#### Scenario: A status with no CID
- **WHEN** a live status has no CID
- **THEN** the live card SHALL NOT offer "Report"
