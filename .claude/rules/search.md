---
paths:
  - "feature/search/impl/src/**"
---

# Search

- `SubmittedSearchStore` holds only what was searched (query and filters), one for each app window. It is the one channel between the Search screen and its second pane; don't add an event bus.
- `SearchFirstPages` shares first-page requests between the result tabs and the pane, so one query is fetched once.
- The pane is the list entry's `detailPlaceholder`: keep its state in the ViewModel (see `navigation.md`).
- After changes run the `search` and `search_filters` journeys at any width, and `search_second_pane` in a wide window.
- `SearchScrollBenchmark` needs a real device, and its pane tests skip on a phone. Don't compare its numbers with `FeedScrollBenchmark`: the search fixture is one page of 10 posts flung both ways, the feed test flings one way through a long list.
