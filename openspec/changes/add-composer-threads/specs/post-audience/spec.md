# Spec Delta

## ADDED Requirements

### Requirement: Audience gates are written with the post
When a post or thread is created with a non-default audience and has no reply target, the app SHALL write the corresponding `app.bsky.feed.threadgate` and/or `app.bsky.feed.postgate` records in the same atomic request as the post records. A threadgate SHALL be written once, at the first post's rkey. A postgate SHALL be written at every post's rkey. If the request fails, neither the posts nor the gates exist. A post or thread with a reply target SHALL carry no gate.

#### Scenario: Everyone + quotes allowed writes no gate records
- **WHEN** the audience is the default (Everyone, quotes allowed)
- **THEN** no threadgate or postgate record is written

#### Scenario: Nobody can reply
- **WHEN** the reply audience is Nobody
- **THEN** a threadgate record is written with `allow` defined as an empty list, at the post's rkey

#### Scenario: Combination of reply rules
- **WHEN** the reply audience is a combination of followers/following/mentioned
- **THEN** a threadgate record is written with `allow` containing exactly the rules for the checked options, at the post's rkey

#### Scenario: Quotes disabled
- **WHEN** quote posts are not allowed
- **THEN** a postgate record is written with a disable-embedding rule, at the post's rkey

#### Scenario: Gates land with the post
- **WHEN** a post with limited replies is created
- **THEN** the post and its threadgate are written by one request, and no gate is written afterwards

#### Scenario: Thread gates
- **WHEN** a three-post thread is created with limited replies and quotes disabled
- **THEN** one threadgate is written at the first post's rkey and three postgates at the three posts' rkeys, in the same request as the posts

#### Scenario: Reply thread has no gates
- **WHEN** a thread that replies to another post is created
- **THEN** no threadgate or postgate record is written

## REMOVED Requirements

### Requirement: Apply audience on post

**Reason**: Gates were written best-effort after the post, so a failed gate write left a post with a wider audience than the user chose. Posts and gates are now one atomic request.

**Migration**: Superseded by "Audience gates are written with the post". The non-blocking "audience settings could not be applied" notice is removed; `nubecita-33bw.8` closes.
