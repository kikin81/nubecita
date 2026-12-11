# store-listing-screenshots Specification

## Purpose

Defines how the Play Store listing's screenshot sets are produced from the offline bench build, what each form factor's images contain, and when they may be published to Play.

## Requirements

### Requirement: Listing screenshots come from an isolated marketing fixture set

The bench build SHALL offer a marketing scenario, selected per launch, that shows a signed-in account with content written for the listing. The fixture set that benchmarks, journeys and smoke tests run against SHALL NOT change when marketing content changes.

#### Scenario: Launching the marketing scenario

- **WHEN** the bench build is launched with the launch extra `scenario` set to `marketing`
- **THEN** the timeline, profile, chats, videos and explore screens show the marketing content from the first frame
- **AND** no network request leaves the device

#### Scenario: Launching without a scenario

- **WHEN** the bench build is launched with no scenario extra after a marketing launch
- **THEN** every screen shows the benchmark fixture set, unchanged

#### Scenario: Marketing content mentions the bench build

- **WHEN** the fixtures are generated and any readable marketing text names the bench build
- **THEN** generation fails and no fixture is written

### Requirement: Marketing translations are deterministic and offline

In the marketing scenario, translating a post SHALL return a translation bundled with the fixtures, for each capture language (English, Spanish, Portuguese), without downloading or running a translation model.

#### Scenario: Translating a foreign-language marketing post

- **WHEN** a marketing post written in another language is translated on a device with no language pack and no network
- **THEN** the post shows the bundled translation in the app's language

#### Scenario: A bundled translation is on screen

- **WHEN** a marketing post shows its bundled translation
- **THEN** the line under it names the source language and credits no translation provider

#### Scenario: A foreign-language post lacks a capture language

- **WHEN** the fixtures are generated and a foreign-language marketing post has no translation for one of the capture languages
- **THEN** generation fails

#### Scenario: The benchmark fixture set is active

- **WHEN** a post is translated while the benchmark fixture set is active
- **THEN** translation behaves as in production, using the on-device model

### Requirement: The storyboard is eight fixed screens

The capture journey SHALL produce, in order: the Following timeline, posts translated in place, the vertical video feed, a thread with a photo gallery, that thread beside the timeline in two panes, a group chat, Explore, and the profile. Each screen SHALL have a fixed theme, and colors SHALL come from the brand palette, never from the device wallpaper.

#### Scenario: Capturing on a phone

- **WHEN** the journey runs on a window too narrow for two panes
- **THEN** it captures seven screens and skips the two-pane screen without failing

#### Scenario: The feed is not on Following

- **WHEN** a screen that starts from the feed finds a tab other than Following selected
- **THEN** the journey selects Following before capturing

#### Scenario: A translation did not appear

- **WHEN** the translated-posts screen does not show every expected translation
- **THEN** that capture fails instead of saving an untranslated screen

### Requirement: One compositor draws every set

Every composed listing image SHALL show the capture as a rounded screen with a thin outline and a soft shadow, with no hardware device bezel.

#### Scenario: Phone set

- **WHEN** the phone set is composed
- **THEN** each image is 1080 x 1920 with a headline and subtitle in the capture's language
- **AND** the caption block takes no more than 20% of the image height

#### Scenario: A caption is missing

- **WHEN** a capture has no headline or subtitle in one of the listing languages
- **THEN** composing the phone set fails and names the missing caption

#### Scenario: Large-screen set

- **WHEN** a tablet image is composed
- **THEN** it is 16:9 and carries no added text

#### Scenario: Wear set

- **WHEN** the Wear set is produced
- **THEN** each image is the raw 1:1 capture with no frame, mask or text

### Requirement: Capture lanes refuse a device that may hold a real session

A capture lane SHALL reinstall the app only on a bench emulator, and SHALL leave the device's status bar, animation, notification and night-mode settings as it found them, whether or not the capture succeeds.

#### Scenario: The serial is not a bench emulator

- **WHEN** a phone, tablet or store-set capture lane is given a serial whose emulator name is not a bench AVD
- **THEN** the lane stops before installing anything

#### Scenario: A capture fails midway

- **WHEN** a capture lane fails after changing device settings
- **THEN** the settings are restored before the lane exits

### Requirement: Screenshots are published only by a deliberate dispatch

Listing screenshots SHALL be uploaded to Play only by a manual dispatch of the upload workflow. Merging images SHALL NOT upload them, and the upload SHALL NOT change listing text, the icon or the feature graphic.

#### Scenario: Images merge to main

- **WHEN** a commit that changes listing images reaches `main`
- **THEN** no upload runs

#### Scenario: A Play review is pending

- **WHEN** a release is promoted while a Play review is pending
- **THEN** the screenshot upload is offered together with the promotion and runs only on the operator's yes

#### Scenario: More than eight images for one device type

- **WHEN** a set holds more than eight images for one device type and language
- **THEN** the upload fails before changing the listing
