window.BENCHMARK_DATA = {
  "lastUpdate": 1798876286190,
  "repoUrl": "https://github.com/kikin81/nubecita",
  "entries": {
    "Benchmark": [
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "2c69ca16ce1793967d162c7088688619a5a3c1bd",
          "message": "ci(release): 1.396.1\n\n## [1.396.1](https://github.com/kikin81/nubecita/compare/v1.396.0...v1.396.1) (2026-12-10)\n\n### Miscellaneous\n\n* **bench:** run the production feed, thread and profile stack on a fixture-backed MockEngine ([#1349](https://github.com/kikin81/nubecita/issues/1349)) ([3c6462b](https://github.com/kikin81/nubecita/commit/3c6462b22d380e44bcd972f3dd9dc338124fdfb5))\n\n### Documentation\n\n* **app-health:** mark the auth_flow dimension as registered ([#1346](https://github.com/kikin81/nubecita/issues/1346)) ([325720d](https://github.com/kikin81/nubecita/commit/325720da6674dc6deeb7b984daf1d474aaab4b30))\n\n### Bug Fixes\n\n* **input:** keep Back working on the video feed with a hardware keyboard on Android 15 and older ([#1350](https://github.com/kikin81/nubecita/issues/1350)) ([6123466](https://github.com/kikin81/nubecita/commit/612346658b78eda2ed3c48f094d15c7a790aa2c7)), closes [#1316](https://github.com/kikin81/nubecita/issues/1316)",
          "timestamp": "2026-12-10T16:14:01Z",
          "url": "https://github.com/kikin81/nubecita/commit/2c69ca16ce1793967d162c7088688619a5a3c1bd"
        },
        "date": 1796922379014,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 50,
            "range": "+/- 4.2%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 346,
            "range": "+/- 44%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 104,
            "range": "+/- 49.4%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1640.112,
            "range": "+/- 3.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1356.271,
            "range": "+/- 3.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1272.542,
            "range": "+/- 12.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1225.039,
            "range": "+/- 23.8%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 564,
            "range": "+/- 1%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "3c590f9ac15a609265c04cb8946304f0e7f313c2",
          "message": "docs(openspec): record the Play Store screenshot refresh (#1357)\n\n* docs(openspec): record the Play Store screenshot refresh\n\nThe change for epic nubecita-621j: a marketing fixture scenario beside\nthe benchmark one, a canned translator for it, the eight-screen\nstoryboard, one compositor for every form factor, and screenshots\npublished only by a manual dispatch that goes with a promote. Adds the\nstore-listing-screenshots capability.\n\nRefs: nubecita-621j\n\n* docs(openspec): credit no provider for bundled translations\n\nThe store captures show translations from the fixtures' table, so the bench build's label names the source language only.\n\nRefs: nubecita-621j\n\n* docs(openspec): correct the cause of the XR translate failure\n\nThe post is opened by the positioning drag's release, not by the tap on the translate chip.\n\nRefs: nubecita-621j",
          "timestamp": "2026-12-11T07:22:25Z",
          "url": "https://github.com/kikin81/nubecita/commit/3c590f9ac15a609265c04cb8946304f0e7f313c2"
        },
        "date": 1796975850785,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 48,
            "range": "+/- 4.7%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 350,
            "range": "+/- 2.5%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 47,
            "range": "+/- 55.4%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1560.513,
            "range": "+/- 6.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1346.901,
            "range": "+/- 6.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1136.872,
            "range": "+/- 27.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1073.349,
            "range": "+/- 18.5%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 594,
            "range": "+/- 1.9%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39",
          "message": "ci(release): 1.396.6\n\n## [1.396.6](https://github.com/kikin81/nubecita/compare/v1.396.5...v1.396.6) (2026-12-12)\n\n### Miscellaneous\n\n* **screenshots:** crop the XR store set to 16:9 ([#1367](https://github.com/kikin81/nubecita/issues/1367)) ([02f286a](https://github.com/kikin81/nubecita/commit/02f286a1b9df8b5ed31251b50856dfa94568c37e))\n* **screenshots:** pin screengrab's device type to phone ([#1369](https://github.com/kikin81/nubecita/issues/1369)) ([90bf210](https://github.com/kikin81/nubecita/commit/90bf2105e36d4e9c2ba152634ebefbff8f888338))\n* **screenshots:** track the foldable, desktop and XR store images ([#1366](https://github.com/kikin81/nubecita/issues/1366)) ([4e52a61](https://github.com/kikin81/nubecita/commit/4e52a612178100144ba256687513bd0cef042e78)), closes [#1363](https://github.com/kikin81/nubecita/issues/1363)\n* **screenshots:** track the Play feature graphic and its source ([#1370](https://github.com/kikin81/nubecita/issues/1370)) ([1387322](https://github.com/kikin81/nubecita/commit/1387322e37773071e2ec541a3b354f1383987dd4))\n* **deps:** update dependency fastlane to v2.243.0 ([#1368](https://github.com/kikin81/nubecita/issues/1368)) ([c273e52](https://github.com/kikin81/nubecita/commit/c273e524f443844db96df08abbbba89c63401cdf))\n\n### Bug Fixes\n\n* **auth:** bump atproto SDK to 10.7.0 so a failed refresh is not retried per request ([#1371](https://github.com/kikin81/nubecita/issues/1371)) ([b7733ba](https://github.com/kikin81/nubecita/commit/b7733ba863626e2629cd962096d8224164700327)), closes [kikin81/atproto-kotlin#247](https://github.com/kikin81/atproto-kotlin/issues/247)",
          "timestamp": "2026-12-12T00:38:45Z",
          "url": "https://github.com/kikin81/nubecita/commit/81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39"
        },
        "date": 1797062520968,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 51,
            "range": "+/- 6.9%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 773,
            "range": "+/- 38.9%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 58,
            "range": "+/- 50.2%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1773.035,
            "range": "+/- 10.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1621.771,
            "range": "+/- 6.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1411.157,
            "range": "+/- 45.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1277.053,
            "range": "+/- 21.7%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 566,
            "range": "+/- 2.9%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39",
          "message": "ci(release): 1.396.6\n\n## [1.396.6](https://github.com/kikin81/nubecita/compare/v1.396.5...v1.396.6) (2026-12-12)\n\n### Miscellaneous\n\n* **screenshots:** crop the XR store set to 16:9 ([#1367](https://github.com/kikin81/nubecita/issues/1367)) ([02f286a](https://github.com/kikin81/nubecita/commit/02f286a1b9df8b5ed31251b50856dfa94568c37e))\n* **screenshots:** pin screengrab's device type to phone ([#1369](https://github.com/kikin81/nubecita/issues/1369)) ([90bf210](https://github.com/kikin81/nubecita/commit/90bf2105e36d4e9c2ba152634ebefbff8f888338))\n* **screenshots:** track the foldable, desktop and XR store images ([#1366](https://github.com/kikin81/nubecita/issues/1366)) ([4e52a61](https://github.com/kikin81/nubecita/commit/4e52a612178100144ba256687513bd0cef042e78)), closes [#1363](https://github.com/kikin81/nubecita/issues/1363)\n* **screenshots:** track the Play feature graphic and its source ([#1370](https://github.com/kikin81/nubecita/issues/1370)) ([1387322](https://github.com/kikin81/nubecita/commit/1387322e37773071e2ec541a3b354f1383987dd4))\n* **deps:** update dependency fastlane to v2.243.0 ([#1368](https://github.com/kikin81/nubecita/issues/1368)) ([c273e52](https://github.com/kikin81/nubecita/commit/c273e524f443844db96df08abbbba89c63401cdf))\n\n### Bug Fixes\n\n* **auth:** bump atproto SDK to 10.7.0 so a failed refresh is not retried per request ([#1371](https://github.com/kikin81/nubecita/issues/1371)) ([b7733ba](https://github.com/kikin81/nubecita/commit/b7733ba863626e2629cd962096d8224164700327)), closes [kikin81/atproto-kotlin#247](https://github.com/kikin81/atproto-kotlin/issues/247)",
          "timestamp": "2026-12-12T00:38:45Z",
          "url": "https://github.com/kikin81/nubecita/commit/81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39"
        },
        "date": 1797148140054,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 51,
            "range": "+/- 8.1%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 356,
            "range": "+/- 2.9%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 114,
            "range": "+/- 5.4%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1281.287,
            "range": "+/- 6.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1234.119,
            "range": "+/- 4.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 866.602,
            "range": "+/- 18.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 891.285,
            "range": "+/- 37.2%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 696,
            "range": "+/- 1.6%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39",
          "message": "ci(release): 1.396.6\n\n## [1.396.6](https://github.com/kikin81/nubecita/compare/v1.396.5...v1.396.6) (2026-12-12)\n\n### Miscellaneous\n\n* **screenshots:** crop the XR store set to 16:9 ([#1367](https://github.com/kikin81/nubecita/issues/1367)) ([02f286a](https://github.com/kikin81/nubecita/commit/02f286a1b9df8b5ed31251b50856dfa94568c37e))\n* **screenshots:** pin screengrab's device type to phone ([#1369](https://github.com/kikin81/nubecita/issues/1369)) ([90bf210](https://github.com/kikin81/nubecita/commit/90bf2105e36d4e9c2ba152634ebefbff8f888338))\n* **screenshots:** track the foldable, desktop and XR store images ([#1366](https://github.com/kikin81/nubecita/issues/1366)) ([4e52a61](https://github.com/kikin81/nubecita/commit/4e52a612178100144ba256687513bd0cef042e78)), closes [#1363](https://github.com/kikin81/nubecita/issues/1363)\n* **screenshots:** track the Play feature graphic and its source ([#1370](https://github.com/kikin81/nubecita/issues/1370)) ([1387322](https://github.com/kikin81/nubecita/commit/1387322e37773071e2ec541a3b354f1383987dd4))\n* **deps:** update dependency fastlane to v2.243.0 ([#1368](https://github.com/kikin81/nubecita/issues/1368)) ([c273e52](https://github.com/kikin81/nubecita/commit/c273e524f443844db96df08abbbba89c63401cdf))\n\n### Bug Fixes\n\n* **auth:** bump atproto SDK to 10.7.0 so a failed refresh is not retried per request ([#1371](https://github.com/kikin81/nubecita/issues/1371)) ([b7733ba](https://github.com/kikin81/nubecita/commit/b7733ba863626e2629cd962096d8224164700327)), closes [kikin81/atproto-kotlin#247](https://github.com/kikin81/atproto-kotlin/issues/247)",
          "timestamp": "2026-12-12T00:38:45Z",
          "url": "https://github.com/kikin81/nubecita/commit/81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39"
        },
        "date": 1797235146453,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 49,
            "range": "+/- 3.2%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 369,
            "range": "+/- 4.3%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 62,
            "range": "+/- 46.4%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1143.244,
            "range": "+/- 3.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1084.871,
            "range": "+/- 7.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 864.796,
            "range": "+/- 23.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 844.422,
            "range": "+/- 38.8%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 707,
            "range": "+/- 1.3%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39",
          "message": "ci(release): 1.396.6\n\n## [1.396.6](https://github.com/kikin81/nubecita/compare/v1.396.5...v1.396.6) (2026-12-12)\n\n### Miscellaneous\n\n* **screenshots:** crop the XR store set to 16:9 ([#1367](https://github.com/kikin81/nubecita/issues/1367)) ([02f286a](https://github.com/kikin81/nubecita/commit/02f286a1b9df8b5ed31251b50856dfa94568c37e))\n* **screenshots:** pin screengrab's device type to phone ([#1369](https://github.com/kikin81/nubecita/issues/1369)) ([90bf210](https://github.com/kikin81/nubecita/commit/90bf2105e36d4e9c2ba152634ebefbff8f888338))\n* **screenshots:** track the foldable, desktop and XR store images ([#1366](https://github.com/kikin81/nubecita/issues/1366)) ([4e52a61](https://github.com/kikin81/nubecita/commit/4e52a612178100144ba256687513bd0cef042e78)), closes [#1363](https://github.com/kikin81/nubecita/issues/1363)\n* **screenshots:** track the Play feature graphic and its source ([#1370](https://github.com/kikin81/nubecita/issues/1370)) ([1387322](https://github.com/kikin81/nubecita/commit/1387322e37773071e2ec541a3b354f1383987dd4))\n* **deps:** update dependency fastlane to v2.243.0 ([#1368](https://github.com/kikin81/nubecita/issues/1368)) ([c273e52](https://github.com/kikin81/nubecita/commit/c273e524f443844db96df08abbbba89c63401cdf))\n\n### Bug Fixes\n\n* **auth:** bump atproto SDK to 10.7.0 so a failed refresh is not retried per request ([#1371](https://github.com/kikin81/nubecita/issues/1371)) ([b7733ba](https://github.com/kikin81/nubecita/commit/b7733ba863626e2629cd962096d8224164700327)), closes [kikin81/atproto-kotlin#247](https://github.com/kikin81/atproto-kotlin/issues/247)",
          "timestamp": "2026-12-12T00:38:45Z",
          "url": "https://github.com/kikin81/nubecita/commit/81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39"
        },
        "date": 1797321288669,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 49,
            "range": "+/- 3.4%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 354,
            "range": "+/- 2.3%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 44,
            "range": "+/- 57.4%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1365.82,
            "range": "+/- 4.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1251.833,
            "range": "+/- 7.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1052.52,
            "range": "+/- 21.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1142.363,
            "range": "+/- 17.3%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 655,
            "range": "+/- 2.9%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "1c2a112416e6b062c9c710c05dc0ace21fa1e9c8",
          "message": "ci(release): 1.396.8\n\n## [1.396.8](https://github.com/kikin81/nubecita/compare/v1.396.7...v1.396.8) (2026-12-15)\n\n### Bug Fixes\n\n* **feed-cache:** trim the cache when a feed is opened ([#1374](https://github.com/kikin81/nubecita/issues/1374)) ([ff5272d](https://github.com/kikin81/nubecita/commit/ff5272d75fee6cc48f0f29bc810e6079ce27949a))",
          "timestamp": "2026-12-15T22:20:25Z",
          "url": "https://github.com/kikin81/nubecita/commit/1c2a112416e6b062c9c710c05dc0ace21fa1e9c8"
        },
        "date": 1797407166182,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 50,
            "range": "+/- 14.8%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 374,
            "range": "+/- 4.6%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 109,
            "range": "+/- 3.4%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 995.169,
            "range": "+/- 10.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 972.192,
            "range": "+/- 6.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 804.284,
            "range": "+/- 17.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 727.6,
            "range": "+/- 13.5%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 795,
            "range": "+/- 3.1%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "nubecita-release-bot[bot]",
            "username": "nubecita-release-bot[bot]",
            "email": "285558953+nubecita-release-bot[bot]@users.noreply.github.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "11bc0bc5ce6e6c6b389e791d55b5cf808917d1ff",
          "message": "chore(bench): regenerate the bench baseline profile (#1372)\n\nCo-authored-by: kikin81 <834204+kikin81@users.noreply.github.com>",
          "timestamp": "2026-12-16T23:06:00Z",
          "url": "https://github.com/kikin81/nubecita/commit/11bc0bc5ce6e6c6b389e791d55b5cf808917d1ff"
        },
        "date": 1797494195578,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 51,
            "range": "+/- 8.5%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 342,
            "range": "+/- 44.3%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 49,
            "range": "+/- 55.8%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1643.195,
            "range": "+/- 4.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1561.676,
            "range": "+/- 6.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1414.978,
            "range": "+/- 14.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1390.002,
            "range": "+/- 8.1%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 561,
            "range": "+/- 0.7%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "7b5bf310dac8f18f23472abebdde19f36076b8a2",
          "message": "ci(release): 1.398.0\n\n## [1.398.0](https://github.com/kikin81/nubecita/compare/v1.397.0...v1.398.0) (2026-12-18)\n\n### Features\n\n* **post-interactions:** finish the tapped action after sign-in ([#1385](https://github.com/kikin81/nubecita/issues/1385)) ([21165a8](https://github.com/kikin81/nubecita/commit/21165a8a2e0b00c94a3d4bb3773ac823dff272ca))\n* **actors:** follow and the remaining writes start sign-in ([#1386](https://github.com/kikin81/nubecita/issues/1386)) ([113320c](https://github.com/kikin81/nubecita/commit/113320c80896cbf0e258a579fa7cecee545a04c4))\n* **analytics:** guest funnel ([#1392](https://github.com/kikin81/nubecita/issues/1392)) ([1cec0ec](https://github.com/kikin81/nubecita/commit/1cec0ecb1c01ec1dd6b53ee8e473c138bc3df2a3))\n* **shell:** guests land in the shell ([#1383](https://github.com/kikin81/nubecita/issues/1383)) ([0d9f2ef](https://github.com/kikin81/nubecita/commit/0d9f2efa25e1f59daf18a84b9749dac5c55872d6))\n* **actors:** hide signed-in-only accounts from guests ([#1379](https://github.com/kikin81/nubecita/issues/1379)) ([ca48264](https://github.com/kikin81/nubecita/commit/ca482646abb857930d4451dade8d701aeb63eae5))\n* **moderation:** hide signed-in-only authors' posts from guests ([#1377](https://github.com/kikin81/nubecita/issues/1377)) ([8ded0c0](https://github.com/kikin81/nubecita/commit/8ded0c0390f06b34a7dbde26ca9c8c1904844368))\n* **search:** let guests search people, feeds and packs and browse Explore ([#1382](https://github.com/kikin81/nubecita/issues/1382)) ([7d12af6](https://github.com/kikin81/nubecita/commit/7d12af6b59ff16a2bd5637c98c90667299204c1d))\n* **feed:** open screens refresh in place and the feed keeps its place at sign-in ([#1391](https://github.com/kikin81/nubecita/issues/1391)) ([5999728](https://github.com/kikin81/nubecita/commit/599972880b1f0a313ea55b0a33d092193199494c))\n* **posts:** read threads, profiles and starter packs as a guest ([#1381](https://github.com/kikin81/nubecita/issues/1381)) ([cab5225](https://github.com/kikin81/nubecita/commit/cab5225ee63317b592d6de3afa179e72e3a73b9c))\n* **feed:** show guests the Discover feed ([#1380](https://github.com/kikin81/nubecita/issues/1380)) ([6896ea7](https://github.com/kikin81/nubecita/commit/6896ea739dcaed0bbf405de7830eed929221c4b2))\n* **auth:** sign in over the shell and come back ([#1384](https://github.com/kikin81/nubecita/issues/1384)) ([c11b609](https://github.com/kikin81/nubecita/commit/c11b6096a6366cc07de0718407a20cdffe9f694f))\n\n### Code Refactoring\n\n* **auth:** add a client seam for reads that work signed out ([#1376](https://github.com/kikin81/nubecita/issues/1376)) ([d1c89f3](https://github.com/kikin81/nubecita/commit/d1c89f31c61d56848a3b42ec879b8d7338163dc9))\n\n### Tests\n\n* **journeys:** bench guest scenario, guest journeys and the top-of-stack gate ([#1393](https://github.com/kikin81/nubecita/issues/1393)) ([64312c7](https://github.com/kikin81/nubecita/commit/64312c734d8a834ee40cbce0eb4cb5a5dac2cbc0))",
          "timestamp": "2026-12-18T06:27:08Z",
          "url": "https://github.com/kikin81/nubecita/commit/7b5bf310dac8f18f23472abebdde19f36076b8a2"
        },
        "date": 1797579973137,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 47,
            "range": "+/- 7.8%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 375,
            "range": "+/- 52.9%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 112,
            "range": "+/- 32.6%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 961.02,
            "range": "+/- 8.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 970.876,
            "range": "+/- 5.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1026.389,
            "range": "+/- 7.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 704.604,
            "range": "+/- 22%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 783,
            "range": "+/- 2.1%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "bdc6fff956eabfbfc4c2dbffabb2d36866d0f5f0",
          "message": "docs(openspec): add composer threads design, plan and spec deltas (#1402)\n\nDesign and implementation plan for writing a thread in the composer\nand publishing it as one atomic applyWrites batch, plus the OpenSpec\nchange add-composer-threads with deltas for feature-composer,\ncore-posting, core-drafts and post-audience.\n\nRefs: nubecita-mwb8",
          "timestamp": "2026-12-19T05:05:59Z",
          "url": "https://github.com/kikin81/nubecita/commit/bdc6fff956eabfbfc4c2dbffabb2d36866d0f5f0"
        },
        "date": 1797666809626,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 65,
            "range": "+/- 8%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 352,
            "range": "+/- 2%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 44,
            "range": "+/- 53.6%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1587.234,
            "range": "+/- 3.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1448.8,
            "range": "+/- 5.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1163.029,
            "range": "+/- 16.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1169.359,
            "range": "+/- 24.4%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 602,
            "range": "+/- 3.8%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "10a2b89298a46d505ef803c8b17e04165025fcf6",
          "message": "ci(release): 1.401.2\n\n## [1.401.2](https://github.com/kikin81/nubecita/compare/v1.401.1...v1.401.2) (2026-12-21)\n\n### Documentation\n\n* **release:** announce threads and live status in the release notes ([#1432](https://github.com/kikin81/nubecita/issues/1432)) ([81609c0](https://github.com/kikin81/nubecita/commit/81609c00ee0f115980d5787277935ea6efd75d7f))\n\n### Performance Improvements\n\n* **app:** regenerate the production baseline profile ([#1433](https://github.com/kikin81/nubecita/issues/1433)) ([f1aa79b](https://github.com/kikin81/nubecita/commit/f1aa79ba892a76b13aec065f23088f0650555421))",
          "timestamp": "2026-12-21T03:10:05Z",
          "url": "https://github.com/kikin81/nubecita/commit/10a2b89298a46d505ef803c8b17e04165025fcf6"
        },
        "date": 1797839275997,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 67,
            "range": "+/- 5.7%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 356,
            "range": "+/- 2.8%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 113,
            "range": "+/- 48.5%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1128.775,
            "range": "+/- 2.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1040.651,
            "range": "+/- 6.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 845.558,
            "range": "+/- 19.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 746.529,
            "range": "+/- 20.8%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 740,
            "range": "+/- 1.3%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "5e807c955c12665378eff0c6eac9a3f7999db15c",
          "message": "ci(release): 1.401.5\n\n## [1.401.5](https://github.com/kikin81/nubecita/compare/v1.401.4...v1.401.5) (2026-12-22)\n\n### Miscellaneous\n\n* **release-slides:** stamp slide copies so the picker keeps their order ([#1440](https://github.com/kikin81/nubecita/issues/1440)) ([28c59c2](https://github.com/kikin81/nubecita/commit/28c59c2c1b2e750abf25a6956899214e58669309))\n\n### Bug Fixes\n\n* **designsystem:** draw the keyboard focus ring in onSurface and on the primary button ([#1439](https://github.com/kikin81/nubecita/issues/1439)) ([b86374c](https://github.com/kikin81/nubecita/commit/b86374c11c4d4f0898418eecc86bb201dc1e4a5e))",
          "timestamp": "2026-12-22T07:29:42Z",
          "url": "https://github.com/kikin81/nubecita/commit/5e807c955c12665378eff0c6eac9a3f7999db15c"
        },
        "date": 1797926014675,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 65,
            "range": "+/- 3%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 358,
            "range": "+/- 2.9%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 113,
            "range": "+/- 31.8%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1316.442,
            "range": "+/- 6.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1153.318,
            "range": "+/- 4.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1116.154,
            "range": "+/- 6.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 925.597,
            "range": "+/- 34.3%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 677,
            "range": "+/- 2.2%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "ff3519b7bd7449218490b3246dc516067bdda6df",
          "message": "ci(release): 1.401.8\n\n## [1.401.8](https://github.com/kikin81/nubecita/compare/v1.401.7...v1.401.8) (2026-12-23)\n\n### Bug Fixes\n\n* **xr:** stop R8 stripping the spatial state callback on headsets ([#1445](https://github.com/kikin81/nubecita/issues/1445)) ([e64c272](https://github.com/kikin81/nubecita/commit/e64c272d71387198440bf7b49758a92689ef43f2))",
          "timestamp": "2026-12-23T05:54:57Z",
          "url": "https://github.com/kikin81/nubecita/commit/ff3519b7bd7449218490b3246dc516067bdda6df"
        },
        "date": 1798011946715,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 68,
            "range": "+/- 7.8%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 355,
            "range": "+/- 1.8%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 106,
            "range": "+/- 25.9%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1158.067,
            "range": "+/- 6.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1045.782,
            "range": "+/- 3.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 883.48,
            "range": "+/- 32%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 815.673,
            "range": "+/- 28.5%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 737,
            "range": "+/- 1.3%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "15438937b57dcca94abc6b61b8d1adf33b71d3c8",
          "message": "docs(xr): record two-panel spike results in the spatial epic (#1454)\n\n* docs(xr): record two-panel spike results in the spatial epic\n\nRecord the emulator answers for S1 and part of S2, plus layout\nnotes, and update the workspace design where they settle a question.\n\nRefs: nubecita-l8ls.1\n\n* docs(xr): clarify open question and split spike rows\n\nRefs: nubecita-l8ls.1",
          "timestamp": "2026-12-24T02:58:27Z",
          "url": "https://github.com/kikin81/nubecita/commit/15438937b57dcca94abc6b61b8d1adf33b71d3c8"
        },
        "date": 1798098420268,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 68,
            "range": "+/- 6.8%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 361,
            "range": "+/- 52.7%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 42,
            "range": "+/- 55.7%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1106.216,
            "range": "+/- 6.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1057.116,
            "range": "+/- 8.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 624.576,
            "range": "+/- 45.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 708.88,
            "range": "+/- 42.1%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 747,
            "range": "+/- 1.4%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "15438937b57dcca94abc6b61b8d1adf33b71d3c8",
          "message": "docs(xr): record two-panel spike results in the spatial epic (#1454)\n\n* docs(xr): record two-panel spike results in the spatial epic\n\nRecord the emulator answers for S1 and part of S2, plus layout\nnotes, and update the workspace design where they settle a question.\n\nRefs: nubecita-l8ls.1\n\n* docs(xr): clarify open question and split spike rows\n\nRefs: nubecita-l8ls.1",
          "timestamp": "2026-12-24T02:58:27Z",
          "url": "https://github.com/kikin81/nubecita/commit/15438937b57dcca94abc6b61b8d1adf33b71d3c8"
        },
        "date": 1798184795694,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 61,
            "range": "+/- 2.9%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 338,
            "range": "+/- 3.8%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 108,
            "range": "+/- 41.5%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1085.839,
            "range": "+/- 10.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1033.887,
            "range": "+/- 4.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 892.106,
            "range": "+/- 9.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 807,
            "range": "+/- 18.1%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 726,
            "range": "+/- 1.4%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "fc6a7a1c8ac82ec9fa9edd405244beb1c7d8c28e",
          "message": "chore(claude): block edits to Room schemas already on main (#1461)\n\n* docs(claude): track tasks in bd and stop requiring a PR per session\n\nCo-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>\nClaude-Session: https://claude.ai/code/session_01BeqmfG1n9E24jh6sxBghTp\n\n* chore(claude): block edits to Room schemas already on main\n\nA PreToolUse hook on Edit and Write exits 2 when the target is an exported\nschema JSON that exists on main. New versions are allowed.\n\nCo-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>\nClaude-Session: https://claude.ai/code/session_01BeqmfG1n9E24jh6sxBghTp\n\n---------\n\nCo-authored-by: Claude <noreply@anthropic.com>",
          "timestamp": "2026-12-26T06:28:26Z",
          "url": "https://github.com/kikin81/nubecita/commit/fc6a7a1c8ac82ec9fa9edd405244beb1c7d8c28e"
        },
        "date": 1798271591587,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 64,
            "range": "+/- 4.9%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 336,
            "range": "+/- 3%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 105,
            "range": "+/- 48.9%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1380.564,
            "range": "+/- 9.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1308.753,
            "range": "+/- 7.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1111.461,
            "range": "+/- 14%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 919.313,
            "range": "+/- 26.1%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 585,
            "range": "+/- 1.3%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "290e4923ef3e37db9a7d300a2e180d6834eadc64",
          "message": "ci(release): 1.406.0\n\n## [1.406.0](https://github.com/kikin81/nubecita/compare/v1.405.0...v1.406.0) (2026-12-27)\n\n### Documentation\n\n* **openspec:** archive the standard.site subscribe change ([#1472](https://github.com/kikin81/nubecita/issues/1472)) ([4359aed](https://github.com/kikin81/nubecita/commit/4359aedfd310512d763f2ab574fc8b598894bc65))\n\n### Features\n\n* **feed:** count link card taps and open them from search and bookmarks ([#1473](https://github.com/kikin81/nubecita/issues/1473)) ([bea103e](https://github.com/kikin81/nubecita/commit/bea103e5e1d2d19900a3ce20c53b17922439a407))",
          "timestamp": "2026-12-27T07:37:40Z",
          "url": "https://github.com/kikin81/nubecita/commit/290e4923ef3e37db9a7d300a2e180d6834eadc64"
        },
        "date": 1798358203314,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 61,
            "range": "+/- 6.2%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 779,
            "range": "+/- 39%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 49,
            "range": "+/- 53.9%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1407.384,
            "range": "+/- 7.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1353.59,
            "range": "+/- 6.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 970.896,
            "range": "+/- 27.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1056.69,
            "range": "+/- 18.9%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 632,
            "range": "+/- 1.3%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "290e4923ef3e37db9a7d300a2e180d6834eadc64",
          "message": "ci(release): 1.406.0\n\n## [1.406.0](https://github.com/kikin81/nubecita/compare/v1.405.0...v1.406.0) (2026-12-27)\n\n### Documentation\n\n* **openspec:** archive the standard.site subscribe change ([#1472](https://github.com/kikin81/nubecita/issues/1472)) ([4359aed](https://github.com/kikin81/nubecita/commit/4359aedfd310512d763f2ab574fc8b598894bc65))\n\n### Features\n\n* **feed:** count link card taps and open them from search and bookmarks ([#1473](https://github.com/kikin81/nubecita/issues/1473)) ([bea103e](https://github.com/kikin81/nubecita/commit/bea103e5e1d2d19900a3ce20c53b17922439a407))",
          "timestamp": "2026-12-27T07:37:40Z",
          "url": "https://github.com/kikin81/nubecita/commit/290e4923ef3e37db9a7d300a2e180d6834eadc64"
        },
        "date": 1798444618495,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 67,
            "range": "+/- 4.7%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 496,
            "range": "+/- 40.9%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 110,
            "range": "+/- 8%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1427.377,
            "range": "+/- 9.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1308.539,
            "range": "+/- 8.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1131.206,
            "range": "+/- 48.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1074.377,
            "range": "+/- 38.5%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 622,
            "range": "+/- 2.1%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "4257026322e55adc0ae86b9123620a136423b83e",
          "message": "ci(release): 1.407.0\n\n## [1.407.0](https://github.com/kikin81/nubecita/compare/v1.406.0...v1.407.0) (2026-12-28)\n\n### Miscellaneous\n\n* **xr:** extract NubecitaOrbiter ([#1475](https://github.com/kikin81/nubecita/issues/1475)) ([25d54c0](https://github.com/kikin81/nubecita/commit/25d54c0d02a4b99b2a2150712bb06120615ac97e))\n* **xr:** store screenshots of the Full Space workspace ([#1486](https://github.com/kikin81/nubecita/issues/1486)) ([71cb3dd](https://github.com/kikin81/nubecita/commit/71cb3dd80f2780a368b820e276da825d98932523))\n\n### Documentation\n\n* **xr:** update spatial epic with headset results and video layout ([#1474](https://github.com/kikin81/nubecita/issues/1474)) ([19a5dc2](https://github.com/kikin81/nubecita/commit/19a5dc24642b8caaa4acc6c6390173dc1ab8665f))\n\n### Features\n\n* **a11y:** add post actions and screen headings for screen readers ([#1476](https://github.com/kikin81/nubecita/issues/1476)) ([b8766f4](https://github.com/kikin81/nubecita/commit/b8766f4b98825aee32f9b3990703482d63e43782))\n* **xr:** cinema layout for video ([#1482](https://github.com/kikin81/nubecita/issues/1482)) ([b53a55e](https://github.com/kikin81/nubecita/commit/b53a55ebaea9f1ead7f9a1c39c275191ef796462))\n* **xr:** composer and media chrome in Orbiters ([#1481](https://github.com/kikin81/nubecita/issues/1481)) ([5d8d85b](https://github.com/kikin81/nubecita/commit/5d8d85b8a4d7fc6242a35e52f48989b08ab3f4ba))\n* **xr:** curved two-panel workspace in Full Space ([#1478](https://github.com/kikin81/nubecita/issues/1478)) ([2310062](https://github.com/kikin81/nubecita/commit/23100629a0c02d37d284b317561f66cb1a208667))\n* **xr:** opt-in companion panel ([#1480](https://github.com/kikin81/nubecita/issues/1480)) ([d27526f](https://github.com/kikin81/nubecita/commit/d27526ff87c120b53f0d3a649af41b52f72c7f08))\n* **xr:** photos that float by themselves ([#1484](https://github.com/kikin81/nubecita/issues/1484)) ([716d0fe](https://github.com/kikin81/nubecita/commit/716d0fe988acbfba41740f97fbb574056cdc95ea))\n* **xr:** resizable panels and keyboard focus across panels ([#1479](https://github.com/kikin81/nubecita/issues/1479)) ([b1e47e4](https://github.com/kikin81/nubecita/commit/b1e47e4585e872cd8558452f7b390d96aae4dd52))\n* **xr:** strip of photos and a resizable photo viewer ([#1487](https://github.com/kikin81/nubecita/issues/1487)) ([49c9c2c](https://github.com/kikin81/nubecita/commit/49c9c2c00554c47c485074bbc81e16477dfdf7ed))\n* **xr:** vertical video feed in Full Space ([#1485](https://github.com/kikin81/nubecita/issues/1485)) ([d66fcb6](https://github.com/kikin81/nubecita/commit/d66fcb6b76c0ec26dca3499306a3ea91d9072c4e))\n\n### Bug Fixes\n\n* **xr:** keep videos and photos in step in full space ([#1488](https://github.com/kikin81/nubecita/issues/1488)) ([f481480](https://github.com/kikin81/nubecita/commit/f48148093a8c250010bc3522a60d044bf2026ee8))",
          "timestamp": "2026-12-28T22:28:14Z",
          "url": "https://github.com/kikin81/nubecita/commit/4257026322e55adc0ae86b9123620a136423b83e"
        },
        "date": 1798530495656,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 68,
            "range": "+/- 5%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 379,
            "range": "+/- 49.9%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 106,
            "range": "+/- 30.8%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1257.065,
            "range": "+/- 2.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1162.371,
            "range": "+/- 9.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1201.653,
            "range": "+/- 22.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 954.969,
            "range": "+/- 37.5%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 732,
            "range": "+/- 2.2%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "4257026322e55adc0ae86b9123620a136423b83e",
          "message": "ci(release): 1.407.0\n\n## [1.407.0](https://github.com/kikin81/nubecita/compare/v1.406.0...v1.407.0) (2026-12-28)\n\n### Miscellaneous\n\n* **xr:** extract NubecitaOrbiter ([#1475](https://github.com/kikin81/nubecita/issues/1475)) ([25d54c0](https://github.com/kikin81/nubecita/commit/25d54c0d02a4b99b2a2150712bb06120615ac97e))\n* **xr:** store screenshots of the Full Space workspace ([#1486](https://github.com/kikin81/nubecita/issues/1486)) ([71cb3dd](https://github.com/kikin81/nubecita/commit/71cb3dd80f2780a368b820e276da825d98932523))\n\n### Documentation\n\n* **xr:** update spatial epic with headset results and video layout ([#1474](https://github.com/kikin81/nubecita/issues/1474)) ([19a5dc2](https://github.com/kikin81/nubecita/commit/19a5dc24642b8caaa4acc6c6390173dc1ab8665f))\n\n### Features\n\n* **a11y:** add post actions and screen headings for screen readers ([#1476](https://github.com/kikin81/nubecita/issues/1476)) ([b8766f4](https://github.com/kikin81/nubecita/commit/b8766f4b98825aee32f9b3990703482d63e43782))\n* **xr:** cinema layout for video ([#1482](https://github.com/kikin81/nubecita/issues/1482)) ([b53a55e](https://github.com/kikin81/nubecita/commit/b53a55ebaea9f1ead7f9a1c39c275191ef796462))\n* **xr:** composer and media chrome in Orbiters ([#1481](https://github.com/kikin81/nubecita/issues/1481)) ([5d8d85b](https://github.com/kikin81/nubecita/commit/5d8d85b8a4d7fc6242a35e52f48989b08ab3f4ba))\n* **xr:** curved two-panel workspace in Full Space ([#1478](https://github.com/kikin81/nubecita/issues/1478)) ([2310062](https://github.com/kikin81/nubecita/commit/23100629a0c02d37d284b317561f66cb1a208667))\n* **xr:** opt-in companion panel ([#1480](https://github.com/kikin81/nubecita/issues/1480)) ([d27526f](https://github.com/kikin81/nubecita/commit/d27526ff87c120b53f0d3a649af41b52f72c7f08))\n* **xr:** photos that float by themselves ([#1484](https://github.com/kikin81/nubecita/issues/1484)) ([716d0fe](https://github.com/kikin81/nubecita/commit/716d0fe988acbfba41740f97fbb574056cdc95ea))\n* **xr:** resizable panels and keyboard focus across panels ([#1479](https://github.com/kikin81/nubecita/issues/1479)) ([b1e47e4](https://github.com/kikin81/nubecita/commit/b1e47e4585e872cd8558452f7b390d96aae4dd52))\n* **xr:** strip of photos and a resizable photo viewer ([#1487](https://github.com/kikin81/nubecita/issues/1487)) ([49c9c2c](https://github.com/kikin81/nubecita/commit/49c9c2c00554c47c485074bbc81e16477dfdf7ed))\n* **xr:** vertical video feed in Full Space ([#1485](https://github.com/kikin81/nubecita/issues/1485)) ([d66fcb6](https://github.com/kikin81/nubecita/commit/d66fcb6b76c0ec26dca3499306a3ea91d9072c4e))\n\n### Bug Fixes\n\n* **xr:** keep videos and photos in step in full space ([#1488](https://github.com/kikin81/nubecita/issues/1488)) ([f481480](https://github.com/kikin81/nubecita/commit/f48148093a8c250010bc3522a60d044bf2026ee8))",
          "timestamp": "2026-12-28T22:28:14Z",
          "url": "https://github.com/kikin81/nubecita/commit/4257026322e55adc0ae86b9123620a136423b83e"
        },
        "date": 1798617070247,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 69,
            "range": "+/- 4.5%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 351,
            "range": "+/- 48.5%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 104,
            "range": "+/- 36.5%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1435.404,
            "range": "+/- 8.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1256.137,
            "range": "+/- 5.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 920.584,
            "range": "+/- 31.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1041.758,
            "range": "+/- 14%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 662,
            "range": "+/- 1.9%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "71740a274fa6db4850c6cf8c206f99579f661d94",
          "message": "ci(release): 1.409.0\n\n## [1.409.0](https://github.com/kikin81/nubecita/compare/v1.408.1...v1.409.0) (2026-12-31)\n\n### Continuous Integration\n\n* cache the test runner's classpath for the nightly instrumented legs ([#1496](https://github.com/kikin81/nubecita/issues/1496)) ([95d19a2](https://github.com/kikin81/nubecita/commit/95d19a262c2e59b5bf98918238865b61bdad59e1))\n\n### Features\n\n* **app:** keep dialog cards off the fold in tabletop posture ([#1498](https://github.com/kikin81/nubecita/issues/1498)) ([7808769](https://github.com/kikin81/nubecita/commit/7808769b82b473c08be1a653698456d081102c90))\n* **app:** open links and attachments beside the app ([#1501](https://github.com/kikin81/nubecita/issues/1501)) ([e45b818](https://github.com/kikin81/nubecita/commit/e45b818ce528b069265f1cf44df13ff27fa808e7))\n* **app:** open posts and profiles in a new window ([#1500](https://github.com/kikin81/nubecita/issues/1500)) ([4f95336](https://github.com/kikin81/nubecita/commit/4f953366f9cfb2167fd7397239762386334117f5))\n* **app:** split the panes at the fold in book posture ([#1499](https://github.com/kikin81/nubecita/issues/1499)) ([85123fc](https://github.com/kikin81/nubecita/commit/85123fcc16b5dfd0f68aa0ed7c8f33f2ac6258f4))\n\n### Tests\n\n* **feed:** run the refresh-at-top test on the real frame clock ([#1497](https://github.com/kikin81/nubecita/issues/1497)) ([c14ea01](https://github.com/kikin81/nubecita/commit/c14ea014242bb0ab617fc3dc0d323ea1f9634a3f))",
          "timestamp": "2026-12-31T07:22:04Z",
          "url": "https://github.com/kikin81/nubecita/commit/71740a274fa6db4850c6cf8c206f99579f661d94"
        },
        "date": 1798703433241,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 62,
            "range": "+/- 2.4%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 364,
            "range": "+/- 2.3%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 54,
            "range": "+/- 52.9%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1266.392,
            "range": "+/- 7.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1089.56,
            "range": "+/- 7.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1100.545,
            "range": "+/- 25.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1087.557,
            "range": "+/- 16.5%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 679,
            "range": "+/- 1.6%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "019a5ff6eb6ac9e64cafbde1f6018d9c26e6b75e",
          "message": "chore(skills): cover updates, device journeys and every store set in prepare-release (#1509)\n\n* chore(skills): cover updates, device journeys and every store set in prepare-release\n\nThe skill checked a fresh flow by hand and asked which features needed new screenshots. It now also checks the update from the production version, runs the device journeys and captures every store set.\n\nRefs: nubecita-y8mg\n\n* chore(skills): quote the version placeholder and name the profile file\n\nRefs: nubecita-y8mg\n\n* chore(skills): pick the right production version and check each screenshot set is complete\n\nRefs: nubecita-y8mg",
          "timestamp": "2027-01-01T01:08:11Z",
          "url": "https://github.com/kikin81/nubecita/commit/019a5ff6eb6ac9e64cafbde1f6018d9c26e6b75e"
        },
        "date": 1798790255533,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 66,
            "range": "+/- 11.9%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 363,
            "range": "+/- 47.7%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 54,
            "range": "+/- 50.1%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1502.146,
            "range": "+/- 11.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1298.458,
            "range": "+/- 4.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 1102.593,
            "range": "+/- 39.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1237.673,
            "range": "+/- 3.8%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 650,
            "range": "+/- 3.1%",
            "unit": "frames"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "09fc60c9a2e000e064b88727ec091c31908ace45",
          "message": "ci(release): 1.411.0\n\n## [1.411.0](https://github.com/kikin81/nubecita/compare/v1.410.0...v1.411.0) (2027-01-01)\n\n### Features\n\n* **designsystem:** move chips and text fields to the expressive styles ([#1511](https://github.com/kikin81/nubecita/issues/1511)) ([49d9cba](https://github.com/kikin81/nubecita/commit/49d9cba2435c79eaf1f5df4a9a02b632e5a52902))",
          "timestamp": "2027-01-01T23:05:23Z",
          "url": "https://github.com/kikin81/nubecita/commit/09fc60c9a2e000e064b88727ec091c31908ace45"
        },
        "date": 1798876283927,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "FeedScrollBenchmark.scrollFeed / frameCount",
            "value": 65,
            "range": "+/- 6.6%",
            "unit": "frames"
          },
          {
            "name": "PostCommentsSheetBenchmark.dragAndScrollCommentsSheetOverVideoPlayback / frameCount",
            "value": 351,
            "range": "+/- 12%",
            "unit": "frames"
          },
          {
            "name": "SearchScrollBenchmark.scrollSearchResults / frameCount",
            "value": 114,
            "range": "+/- 44%",
            "unit": "frames"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / timeToInitialDisplayMs",
            "value": 1307.303,
            "range": "+/- 4.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / timeToInitialDisplayMs",
            "value": 1187.505,
            "range": "+/- 3.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / timeToInitialDisplayMs",
            "value": 953.593,
            "range": "+/- 24.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / timeToInitialDisplayMs",
            "value": 807.328,
            "range": "+/- 31.5%",
            "unit": "ms"
          },
          {
            "name": "VideoFeedScrollBenchmark.scrollVideoFeed / frameCount",
            "value": 667,
            "range": "+/- 2.1%",
            "unit": "frames"
          }
        ]
      }
    ],
    "Baseline profile effectiveness": [
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "2c69ca16ce1793967d162c7088688619a5a3c1bd",
          "message": "ci(release): 1.396.1\n\n## [1.396.1](https://github.com/kikin81/nubecita/compare/v1.396.0...v1.396.1) (2026-12-10)\n\n### Miscellaneous\n\n* **bench:** run the production feed, thread and profile stack on a fixture-backed MockEngine ([#1349](https://github.com/kikin81/nubecita/issues/1349)) ([3c6462b](https://github.com/kikin81/nubecita/commit/3c6462b22d380e44bcd972f3dd9dc338124fdfb5))\n\n### Documentation\n\n* **app-health:** mark the auth_flow dimension as registered ([#1346](https://github.com/kikin81/nubecita/issues/1346)) ([325720d](https://github.com/kikin81/nubecita/commit/325720da6674dc6deeb7b984daf1d474aaab4b30))\n\n### Bug Fixes\n\n* **input:** keep Back working on the video feed with a hardware keyboard on Android 15 and older ([#1350](https://github.com/kikin81/nubecita/issues/1350)) ([6123466](https://github.com/kikin81/nubecita/commit/612346658b78eda2ed3c48f094d15c7a790aa2c7)), closes [#1316](https://github.com/kikin81/nubecita/issues/1316)",
          "timestamp": "2026-12-10T16:14:01Z",
          "url": "https://github.com/kikin81/nubecita/commit/2c69ca16ce1793967d162c7088688619a5a3c1bd"
        },
        "date": 1796922384536,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 197,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 10.368,
            "range": "+/- 100.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 73,
            "range": "+/- 7.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 169.817,
            "range": "+/- 84.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0.6%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 24.306,
            "range": "+/- 34.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 0,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0,
            "range": "+/- 0%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 1,
            "range": "+/- 81.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.05,
            "range": "+/- 207.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 410,
            "range": "+/- 51.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 1258.204,
            "range": "+/- 28.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 149.1%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 200.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 45,
            "range": "+/- 27.6%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 511.124,
            "range": "+/- 16.1%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "3c590f9ac15a609265c04cb8946304f0e7f313c2",
          "message": "docs(openspec): record the Play Store screenshot refresh (#1357)\n\n* docs(openspec): record the Play Store screenshot refresh\n\nThe change for epic nubecita-621j: a marketing fixture scenario beside\nthe benchmark one, a canned translator for it, the eight-screen\nstoryboard, one compositor for every form factor, and screenshots\npublished only by a manual dispatch that goes with a promote. Adds the\nstore-listing-screenshots capability.\n\nRefs: nubecita-621j\n\n* docs(openspec): credit no provider for bundled translations\n\nThe store captures show translations from the fixtures' table, so the bench build's label names the source language only.\n\nRefs: nubecita-621j\n\n* docs(openspec): correct the cause of the XR translate failure\n\nThe post is opened by the positioning drag's release, not by the tap on the translate chip.\n\nRefs: nubecita-621j",
          "timestamp": "2026-12-11T07:22:25Z",
          "url": "https://github.com/kikin81/nubecita/commit/3c590f9ac15a609265c04cb8946304f0e7f313c2"
        },
        "date": 1796975856006,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 13.988,
            "range": "+/- 135.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 72,
            "range": "+/- 4.7%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 215.343,
            "range": "+/- 24.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0.6%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 23.055,
            "range": "+/- 43.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 0,
            "range": "+/- 223.6%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0,
            "range": "+/- 223.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 2,
            "range": "+/- 95.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.06,
            "range": "+/- 116%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 301,
            "range": "+/- 43%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 1022.573,
            "range": "+/- 21.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 149.1%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 180.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 52,
            "range": "+/- 29.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 257.709,
            "range": "+/- 49.5%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39",
          "message": "ci(release): 1.396.6\n\n## [1.396.6](https://github.com/kikin81/nubecita/compare/v1.396.5...v1.396.6) (2026-12-12)\n\n### Miscellaneous\n\n* **screenshots:** crop the XR store set to 16:9 ([#1367](https://github.com/kikin81/nubecita/issues/1367)) ([02f286a](https://github.com/kikin81/nubecita/commit/02f286a1b9df8b5ed31251b50856dfa94568c37e))\n* **screenshots:** pin screengrab's device type to phone ([#1369](https://github.com/kikin81/nubecita/issues/1369)) ([90bf210](https://github.com/kikin81/nubecita/commit/90bf2105e36d4e9c2ba152634ebefbff8f888338))\n* **screenshots:** track the foldable, desktop and XR store images ([#1366](https://github.com/kikin81/nubecita/issues/1366)) ([4e52a61](https://github.com/kikin81/nubecita/commit/4e52a612178100144ba256687513bd0cef042e78)), closes [#1363](https://github.com/kikin81/nubecita/issues/1363)\n* **screenshots:** track the Play feature graphic and its source ([#1370](https://github.com/kikin81/nubecita/issues/1370)) ([1387322](https://github.com/kikin81/nubecita/commit/1387322e37773071e2ec541a3b354f1383987dd4))\n* **deps:** update dependency fastlane to v2.243.0 ([#1368](https://github.com/kikin81/nubecita/issues/1368)) ([c273e52](https://github.com/kikin81/nubecita/commit/c273e524f443844db96df08abbbba89c63401cdf))\n\n### Bug Fixes\n\n* **auth:** bump atproto SDK to 10.7.0 so a failed refresh is not retried per request ([#1371](https://github.com/kikin81/nubecita/issues/1371)) ([b7733ba](https://github.com/kikin81/nubecita/commit/b7733ba863626e2629cd962096d8224164700327)), closes [kikin81/atproto-kotlin#247](https://github.com/kikin81/atproto-kotlin/issues/247)",
          "timestamp": "2026-12-12T00:38:45Z",
          "url": "https://github.com/kikin81/nubecita/commit/81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39"
        },
        "date": 1797235152214,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 11.728,
            "range": "+/- 76.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 76,
            "range": "+/- 3.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 170.351,
            "range": "+/- 28.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 5.787,
            "range": "+/- 63.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 91.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0.707,
            "range": "+/- 199.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 2,
            "range": "+/- 94.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.04,
            "range": "+/- 121.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 353,
            "range": "+/- 137%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 824.632,
            "range": "+/- 56.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 149.1%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 183.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 68,
            "range": "+/- 58%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 324.175,
            "range": "+/- 61.2%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39",
          "message": "ci(release): 1.396.6\n\n## [1.396.6](https://github.com/kikin81/nubecita/compare/v1.396.5...v1.396.6) (2026-12-12)\n\n### Miscellaneous\n\n* **screenshots:** crop the XR store set to 16:9 ([#1367](https://github.com/kikin81/nubecita/issues/1367)) ([02f286a](https://github.com/kikin81/nubecita/commit/02f286a1b9df8b5ed31251b50856dfa94568c37e))\n* **screenshots:** pin screengrab's device type to phone ([#1369](https://github.com/kikin81/nubecita/issues/1369)) ([90bf210](https://github.com/kikin81/nubecita/commit/90bf2105e36d4e9c2ba152634ebefbff8f888338))\n* **screenshots:** track the foldable, desktop and XR store images ([#1366](https://github.com/kikin81/nubecita/issues/1366)) ([4e52a61](https://github.com/kikin81/nubecita/commit/4e52a612178100144ba256687513bd0cef042e78)), closes [#1363](https://github.com/kikin81/nubecita/issues/1363)\n* **screenshots:** track the Play feature graphic and its source ([#1370](https://github.com/kikin81/nubecita/issues/1370)) ([1387322](https://github.com/kikin81/nubecita/commit/1387322e37773071e2ec541a3b354f1383987dd4))\n* **deps:** update dependency fastlane to v2.243.0 ([#1368](https://github.com/kikin81/nubecita/issues/1368)) ([c273e52](https://github.com/kikin81/nubecita/commit/c273e524f443844db96df08abbbba89c63401cdf))\n\n### Bug Fixes\n\n* **auth:** bump atproto SDK to 10.7.0 so a failed refresh is not retried per request ([#1371](https://github.com/kikin81/nubecita/issues/1371)) ([b7733ba](https://github.com/kikin81/nubecita/commit/b7733ba863626e2629cd962096d8224164700327)), closes [kikin81/atproto-kotlin#247](https://github.com/kikin81/atproto-kotlin/issues/247)",
          "timestamp": "2026-12-12T00:38:45Z",
          "url": "https://github.com/kikin81/nubecita/commit/81870cc74f9ebd7f3867bbdc4f0b04363e0d7e39"
        },
        "date": 1797321293282,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 12.036,
            "range": "+/- 22.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 73,
            "range": "+/- 5.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 196.023,
            "range": "+/- 21.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 16.61,
            "range": "+/- 71.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 55.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 2.466,
            "range": "+/- 120.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 1,
            "range": "+/- 81.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.039,
            "range": "+/- 209.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 459,
            "range": "+/- 29%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 1112.356,
            "range": "+/- 32.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 149.1%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 187.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 58,
            "range": "+/- 26.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 270.998,
            "range": "+/- 42.9%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "5e807c955c12665378eff0c6eac9a3f7999db15c",
          "message": "ci(release): 1.401.5\n\n## [1.401.5](https://github.com/kikin81/nubecita/compare/v1.401.4...v1.401.5) (2026-12-22)\n\n### Miscellaneous\n\n* **release-slides:** stamp slide copies so the picker keeps their order ([#1440](https://github.com/kikin81/nubecita/issues/1440)) ([28c59c2](https://github.com/kikin81/nubecita/commit/28c59c2c1b2e750abf25a6956899214e58669309))\n\n### Bug Fixes\n\n* **designsystem:** draw the keyboard focus ring in onSurface and on the primary button ([#1439](https://github.com/kikin81/nubecita/issues/1439)) ([b86374c](https://github.com/kikin81/nubecita/commit/b86374c11c4d4f0898418eecc86bb201dc1e4a5e))",
          "timestamp": "2026-12-22T07:29:42Z",
          "url": "https://github.com/kikin81/nubecita/commit/5e807c955c12665378eff0c6eac9a3f7999db15c"
        },
        "date": 1797926022849,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 20.256,
            "range": "+/- 75.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 77,
            "range": "+/- 13.5%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 210.043,
            "range": "+/- 16.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 139,
            "range": "+/- 0.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 15.599,
            "range": "+/- 61.6%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 83.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0.535,
            "range": "+/- 126.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 2,
            "range": "+/- 94.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.086,
            "range": "+/- 126.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 377,
            "range": "+/- 71.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 976.894,
            "range": "+/- 38.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 153.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 59,
            "range": "+/- 43.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 442.923,
            "range": "+/- 54.8%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "ff3519b7bd7449218490b3246dc516067bdda6df",
          "message": "ci(release): 1.401.8\n\n## [1.401.8](https://github.com/kikin81/nubecita/compare/v1.401.7...v1.401.8) (2026-12-23)\n\n### Bug Fixes\n\n* **xr:** stop R8 stripping the spatial state callback on headsets ([#1445](https://github.com/kikin81/nubecita/issues/1445)) ([e64c272](https://github.com/kikin81/nubecita/commit/e64c272d71387198440bf7b49758a92689ef43f2))",
          "timestamp": "2026-12-23T05:54:57Z",
          "url": "https://github.com/kikin81/nubecita/commit/ff3519b7bd7449218490b3246dc516067bdda6df"
        },
        "date": 1798011950523,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0.5%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 9.735,
            "range": "+/- 35.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 102,
            "range": "+/- 38.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 269.372,
            "range": "+/- 27.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 139,
            "range": "+/- 0.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 8.99,
            "range": "+/- 46.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 37.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0.866,
            "range": "+/- 161.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 3,
            "range": "+/- 91.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.064,
            "range": "+/- 106.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 389,
            "range": "+/- 90.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 657.034,
            "range": "+/- 60.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 211.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 64,
            "range": "+/- 54.5%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 224.51,
            "range": "+/- 78.5%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "15438937b57dcca94abc6b61b8d1adf33b71d3c8",
          "message": "docs(xr): record two-panel spike results in the spatial epic (#1454)\n\n* docs(xr): record two-panel spike results in the spatial epic\n\nRecord the emulator answers for S1 and part of S2, plus layout\nnotes, and update the workspace design where they settle a question.\n\nRefs: nubecita-l8ls.1\n\n* docs(xr): clarify open question and split spike rows\n\nRefs: nubecita-l8ls.1",
          "timestamp": "2026-12-24T02:58:27Z",
          "url": "https://github.com/kikin81/nubecita/commit/15438937b57dcca94abc6b61b8d1adf33b71d3c8"
        },
        "date": 1798098426241,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 17.175,
            "range": "+/- 38.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 68,
            "range": "+/- 5.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 185.221,
            "range": "+/- 43.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 139,
            "range": "+/- 0.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 10.012,
            "range": "+/- 57.4%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 37.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 2.946,
            "range": "+/- 76.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 3,
            "range": "+/- 91.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.062,
            "range": "+/- 172.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 408,
            "range": "+/- 104.5%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 475.998,
            "range": "+/- 79.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 174.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 66,
            "range": "+/- 55.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 257.149,
            "range": "+/- 80%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "15438937b57dcca94abc6b61b8d1adf33b71d3c8",
          "message": "docs(xr): record two-panel spike results in the spatial epic (#1454)\n\n* docs(xr): record two-panel spike results in the spatial epic\n\nRecord the emulator answers for S1 and part of S2, plus layout\nnotes, and update the workspace design where they settle a question.\n\nRefs: nubecita-l8ls.1\n\n* docs(xr): clarify open question and split spike rows\n\nRefs: nubecita-l8ls.1",
          "timestamp": "2026-12-24T02:58:27Z",
          "url": "https://github.com/kikin81/nubecita/commit/15438937b57dcca94abc6b61b8d1adf33b71d3c8"
        },
        "date": 1798184799786,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 11.121,
            "range": "+/- 33.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 67,
            "range": "+/- 11.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 135.808,
            "range": "+/- 10.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 12.722,
            "range": "+/- 66.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 2,
            "range": "+/- 91.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0.757,
            "range": "+/- 94.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 2,
            "range": "+/- 94.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.068,
            "range": "+/- 113.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 413,
            "range": "+/- 128.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 807.681,
            "range": "+/- 51.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 158%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 61,
            "range": "+/- 58.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 116.097,
            "range": "+/- 86.8%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "fc6a7a1c8ac82ec9fa9edd405244beb1c7d8c28e",
          "message": "chore(claude): block edits to Room schemas already on main (#1461)\n\n* docs(claude): track tasks in bd and stop requiring a PR per session\n\nCo-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>\nClaude-Session: https://claude.ai/code/session_01BeqmfG1n9E24jh6sxBghTp\n\n* chore(claude): block edits to Room schemas already on main\n\nA PreToolUse hook on Edit and Write exits 2 when the target is an exported\nschema JSON that exists on main. New versions are allowed.\n\nCo-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>\nClaude-Session: https://claude.ai/code/session_01BeqmfG1n9E24jh6sxBghTp\n\n---------\n\nCo-authored-by: Claude <noreply@anthropic.com>",
          "timestamp": "2026-12-26T06:28:26Z",
          "url": "https://github.com/kikin81/nubecita/commit/fc6a7a1c8ac82ec9fa9edd405244beb1c7d8c28e"
        },
        "date": 1798271596981,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 12.986,
            "range": "+/- 46.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 75,
            "range": "+/- 15.5%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 253.835,
            "range": "+/- 12.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 18.742,
            "range": "+/- 9.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 60.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 4.844,
            "range": "+/- 80.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 2,
            "range": "+/- 71.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.053,
            "range": "+/- 163.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 496,
            "range": "+/- 85.7%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 929.252,
            "range": "+/- 36.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 162.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 79,
            "range": "+/- 55.7%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 282.789,
            "range": "+/- 86.4%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "290e4923ef3e37db9a7d300a2e180d6834eadc64",
          "message": "ci(release): 1.406.0\n\n## [1.406.0](https://github.com/kikin81/nubecita/compare/v1.405.0...v1.406.0) (2026-12-27)\n\n### Documentation\n\n* **openspec:** archive the standard.site subscribe change ([#1472](https://github.com/kikin81/nubecita/issues/1472)) ([4359aed](https://github.com/kikin81/nubecita/commit/4359aedfd310512d763f2ab574fc8b598894bc65))\n\n### Features\n\n* **feed:** count link card taps and open them from search and bookmarks ([#1473](https://github.com/kikin81/nubecita/issues/1473)) ([bea103e](https://github.com/kikin81/nubecita/commit/bea103e5e1d2d19900a3ce20c53b17922439a407))",
          "timestamp": "2026-12-27T07:37:40Z",
          "url": "https://github.com/kikin81/nubecita/commit/290e4923ef3e37db9a7d300a2e180d6834eadc64"
        },
        "date": 1798444623579,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 10.41,
            "range": "+/- 31%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 68,
            "range": "+/- 17.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 171.732,
            "range": "+/- 43.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 15.036,
            "range": "+/- 32.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 3,
            "range": "+/- 26.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 6.517,
            "range": "+/- 90.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 153.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 555,
            "range": "+/- 53.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 1352.505,
            "range": "+/- 34.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 1,
            "range": "+/- 104.6%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0.023,
            "range": "+/- 159.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 58,
            "range": "+/- 26.6%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 274.618,
            "range": "+/- 53.3%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "4257026322e55adc0ae86b9123620a136423b83e",
          "message": "ci(release): 1.407.0\n\n## [1.407.0](https://github.com/kikin81/nubecita/compare/v1.406.0...v1.407.0) (2026-12-28)\n\n### Miscellaneous\n\n* **xr:** extract NubecitaOrbiter ([#1475](https://github.com/kikin81/nubecita/issues/1475)) ([25d54c0](https://github.com/kikin81/nubecita/commit/25d54c0d02a4b99b2a2150712bb06120615ac97e))\n* **xr:** store screenshots of the Full Space workspace ([#1486](https://github.com/kikin81/nubecita/issues/1486)) ([71cb3dd](https://github.com/kikin81/nubecita/commit/71cb3dd80f2780a368b820e276da825d98932523))\n\n### Documentation\n\n* **xr:** update spatial epic with headset results and video layout ([#1474](https://github.com/kikin81/nubecita/issues/1474)) ([19a5dc2](https://github.com/kikin81/nubecita/commit/19a5dc24642b8caaa4acc6c6390173dc1ab8665f))\n\n### Features\n\n* **a11y:** add post actions and screen headings for screen readers ([#1476](https://github.com/kikin81/nubecita/issues/1476)) ([b8766f4](https://github.com/kikin81/nubecita/commit/b8766f4b98825aee32f9b3990703482d63e43782))\n* **xr:** cinema layout for video ([#1482](https://github.com/kikin81/nubecita/issues/1482)) ([b53a55e](https://github.com/kikin81/nubecita/commit/b53a55ebaea9f1ead7f9a1c39c275191ef796462))\n* **xr:** composer and media chrome in Orbiters ([#1481](https://github.com/kikin81/nubecita/issues/1481)) ([5d8d85b](https://github.com/kikin81/nubecita/commit/5d8d85b8a4d7fc6242a35e52f48989b08ab3f4ba))\n* **xr:** curved two-panel workspace in Full Space ([#1478](https://github.com/kikin81/nubecita/issues/1478)) ([2310062](https://github.com/kikin81/nubecita/commit/23100629a0c02d37d284b317561f66cb1a208667))\n* **xr:** opt-in companion panel ([#1480](https://github.com/kikin81/nubecita/issues/1480)) ([d27526f](https://github.com/kikin81/nubecita/commit/d27526ff87c120b53f0d3a649af41b52f72c7f08))\n* **xr:** photos that float by themselves ([#1484](https://github.com/kikin81/nubecita/issues/1484)) ([716d0fe](https://github.com/kikin81/nubecita/commit/716d0fe988acbfba41740f97fbb574056cdc95ea))\n* **xr:** resizable panels and keyboard focus across panels ([#1479](https://github.com/kikin81/nubecita/issues/1479)) ([b1e47e4](https://github.com/kikin81/nubecita/commit/b1e47e4585e872cd8558452f7b390d96aae4dd52))\n* **xr:** strip of photos and a resizable photo viewer ([#1487](https://github.com/kikin81/nubecita/issues/1487)) ([49c9c2c](https://github.com/kikin81/nubecita/commit/49c9c2c00554c47c485074bbc81e16477dfdf7ed))\n* **xr:** vertical video feed in Full Space ([#1485](https://github.com/kikin81/nubecita/issues/1485)) ([d66fcb6](https://github.com/kikin81/nubecita/commit/d66fcb6b76c0ec26dca3499306a3ea91d9072c4e))\n\n### Bug Fixes\n\n* **xr:** keep videos and photos in step in full space ([#1488](https://github.com/kikin81/nubecita/issues/1488)) ([f481480](https://github.com/kikin81/nubecita/commit/f48148093a8c250010bc3522a60d044bf2026ee8))",
          "timestamp": "2026-12-28T22:28:14Z",
          "url": "https://github.com/kikin81/nubecita/commit/4257026322e55adc0ae86b9123620a136423b83e"
        },
        "date": 1798530500420,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 14.245,
            "range": "+/- 51.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 69,
            "range": "+/- 21.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 206.971,
            "range": "+/- 41.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 14.427,
            "range": "+/- 53%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 60.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0.811,
            "range": "+/- 87.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 2,
            "range": "+/- 79.1%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.147,
            "range": "+/- 202%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 429,
            "range": "+/- 123.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 875.953,
            "range": "+/- 66.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 155.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 67,
            "range": "+/- 54.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 359.958,
            "range": "+/- 56.3%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "4257026322e55adc0ae86b9123620a136423b83e",
          "message": "ci(release): 1.407.0\n\n## [1.407.0](https://github.com/kikin81/nubecita/compare/v1.406.0...v1.407.0) (2026-12-28)\n\n### Miscellaneous\n\n* **xr:** extract NubecitaOrbiter ([#1475](https://github.com/kikin81/nubecita/issues/1475)) ([25d54c0](https://github.com/kikin81/nubecita/commit/25d54c0d02a4b99b2a2150712bb06120615ac97e))\n* **xr:** store screenshots of the Full Space workspace ([#1486](https://github.com/kikin81/nubecita/issues/1486)) ([71cb3dd](https://github.com/kikin81/nubecita/commit/71cb3dd80f2780a368b820e276da825d98932523))\n\n### Documentation\n\n* **xr:** update spatial epic with headset results and video layout ([#1474](https://github.com/kikin81/nubecita/issues/1474)) ([19a5dc2](https://github.com/kikin81/nubecita/commit/19a5dc24642b8caaa4acc6c6390173dc1ab8665f))\n\n### Features\n\n* **a11y:** add post actions and screen headings for screen readers ([#1476](https://github.com/kikin81/nubecita/issues/1476)) ([b8766f4](https://github.com/kikin81/nubecita/commit/b8766f4b98825aee32f9b3990703482d63e43782))\n* **xr:** cinema layout for video ([#1482](https://github.com/kikin81/nubecita/issues/1482)) ([b53a55e](https://github.com/kikin81/nubecita/commit/b53a55ebaea9f1ead7f9a1c39c275191ef796462))\n* **xr:** composer and media chrome in Orbiters ([#1481](https://github.com/kikin81/nubecita/issues/1481)) ([5d8d85b](https://github.com/kikin81/nubecita/commit/5d8d85b8a4d7fc6242a35e52f48989b08ab3f4ba))\n* **xr:** curved two-panel workspace in Full Space ([#1478](https://github.com/kikin81/nubecita/issues/1478)) ([2310062](https://github.com/kikin81/nubecita/commit/23100629a0c02d37d284b317561f66cb1a208667))\n* **xr:** opt-in companion panel ([#1480](https://github.com/kikin81/nubecita/issues/1480)) ([d27526f](https://github.com/kikin81/nubecita/commit/d27526ff87c120b53f0d3a649af41b52f72c7f08))\n* **xr:** photos that float by themselves ([#1484](https://github.com/kikin81/nubecita/issues/1484)) ([716d0fe](https://github.com/kikin81/nubecita/commit/716d0fe988acbfba41740f97fbb574056cdc95ea))\n* **xr:** resizable panels and keyboard focus across panels ([#1479](https://github.com/kikin81/nubecita/issues/1479)) ([b1e47e4](https://github.com/kikin81/nubecita/commit/b1e47e4585e872cd8558452f7b390d96aae4dd52))\n* **xr:** strip of photos and a resizable photo viewer ([#1487](https://github.com/kikin81/nubecita/issues/1487)) ([49c9c2c](https://github.com/kikin81/nubecita/commit/49c9c2c00554c47c485074bbc81e16477dfdf7ed))\n* **xr:** vertical video feed in Full Space ([#1485](https://github.com/kikin81/nubecita/issues/1485)) ([d66fcb6](https://github.com/kikin81/nubecita/commit/d66fcb6b76c0ec26dca3499306a3ea91d9072c4e))\n\n### Bug Fixes\n\n* **xr:** keep videos and photos in step in full space ([#1488](https://github.com/kikin81/nubecita/issues/1488)) ([f481480](https://github.com/kikin81/nubecita/commit/f48148093a8c250010bc3522a60d044bf2026ee8))",
          "timestamp": "2026-12-28T22:28:14Z",
          "url": "https://github.com/kikin81/nubecita/commit/4257026322e55adc0ae86b9123620a136423b83e"
        },
        "date": 1798617075784,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 23.191,
            "range": "+/- 62.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 71,
            "range": "+/- 25.3%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 180.05,
            "range": "+/- 45.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 20.035,
            "range": "+/- 53.1%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 3,
            "range": "+/- 49.8%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 4.953,
            "range": "+/- 73.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 3,
            "range": "+/- 74.7%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.176,
            "range": "+/- 62.5%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 420,
            "range": "+/- 122.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 1113.915,
            "range": "+/- 53.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 156.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 67,
            "range": "+/- 50.1%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 398.266,
            "range": "+/- 51.1%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "committer": {
            "name": "semantic-release-bot",
            "username": "semantic-release-bot",
            "email": "semantic-release-bot@martynus.net"
          },
          "id": "71740a274fa6db4850c6cf8c206f99579f661d94",
          "message": "ci(release): 1.409.0\n\n## [1.409.0](https://github.com/kikin81/nubecita/compare/v1.408.1...v1.409.0) (2026-12-31)\n\n### Continuous Integration\n\n* cache the test runner's classpath for the nightly instrumented legs ([#1496](https://github.com/kikin81/nubecita/issues/1496)) ([95d19a2](https://github.com/kikin81/nubecita/commit/95d19a262c2e59b5bf98918238865b61bdad59e1))\n\n### Features\n\n* **app:** keep dialog cards off the fold in tabletop posture ([#1498](https://github.com/kikin81/nubecita/issues/1498)) ([7808769](https://github.com/kikin81/nubecita/commit/7808769b82b473c08be1a653698456d081102c90))\n* **app:** open links and attachments beside the app ([#1501](https://github.com/kikin81/nubecita/issues/1501)) ([e45b818](https://github.com/kikin81/nubecita/commit/e45b818ce528b069265f1cf44df13ff27fa808e7))\n* **app:** open posts and profiles in a new window ([#1500](https://github.com/kikin81/nubecita/issues/1500)) ([4f95336](https://github.com/kikin81/nubecita/commit/4f953366f9cfb2167fd7397239762386334117f5))\n* **app:** split the panes at the fold in book posture ([#1499](https://github.com/kikin81/nubecita/issues/1499)) ([85123fc](https://github.com/kikin81/nubecita/commit/85123fcc16b5dfd0f68aa0ed7c8f33f2ac6258f4))\n\n### Tests\n\n* **feed:** run the refresh-at-top test on the real frame clock ([#1497](https://github.com/kikin81/nubecita/issues/1497)) ([c14ea01](https://github.com/kikin81/nubecita/commit/c14ea014242bb0ab617fc3dc0d323ea1f9634a3f))",
          "timestamp": "2026-12-31T07:22:04Z",
          "url": "https://github.com/kikin81/nubecita/commit/71740a274fa6db4850c6cf8c206f99579f661d94"
        },
        "date": 1798703438831,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0.2%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 9.031,
            "range": "+/- 54%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 69,
            "range": "+/- 17.5%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 255.817,
            "range": "+/- 35.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0.6%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 20.283,
            "range": "+/- 38.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 63.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0.587,
            "range": "+/- 122.3%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 3,
            "range": "+/- 74.7%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.102,
            "range": "+/- 73.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 442,
            "range": "+/- 120.1%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 934.088,
            "range": "+/- 56.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 161.9%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 78,
            "range": "+/- 56.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 309.984,
            "range": "+/- 88.4%",
            "unit": "ms"
          }
        ]
      },
      {
        "commit": {
          "author": {
            "name": "Francisco Velazquez",
            "username": "kikin81",
            "email": "kikin81@gmail.com"
          },
          "committer": {
            "name": "GitHub",
            "username": "web-flow",
            "email": "noreply@github.com"
          },
          "id": "019a5ff6eb6ac9e64cafbde1f6018d9c26e6b75e",
          "message": "chore(skills): cover updates, device journeys and every store set in prepare-release (#1509)\n\n* chore(skills): cover updates, device journeys and every store set in prepare-release\n\nThe skill checked a fresh flow by hand and asked which features needed new screenshots. It now also checks the update from the production version, runs the device journeys and captures every store set.\n\nRefs: nubecita-y8mg\n\n* chore(skills): quote the version placeholder and name the profile file\n\nRefs: nubecita-y8mg\n\n* chore(skills): pick the right production version and check each screenshot set is complete\n\nRefs: nubecita-y8mg",
          "timestamp": "2027-01-01T01:08:11Z",
          "url": "https://github.com/kikin81/nubecita/commit/019a5ff6eb6ac9e64cafbde1f6018d9c26e6b75e"
        },
        "date": 1798790261038,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitCount",
            "value": 193,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / ClassInitSumMs",
            "value": 10.09,
            "range": "+/- 40.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationCount",
            "value": 69,
            "range": "+/- 16.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-None] / JIT compilationSumMs",
            "value": 283.013,
            "range": "+/- 52.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitCount",
            "value": 141,
            "range": "+/- 0.6%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / ClassInitSumMs",
            "value": 20.65,
            "range": "+/- 59.7%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationCount",
            "value": 1,
            "range": "+/- 0%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[COLD-BaselineProfile] / JIT compilationSumMs",
            "value": 0.741,
            "range": "+/- 144.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitCount",
            "value": 2,
            "range": "+/- 35.4%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / ClassInitSumMs",
            "value": 0.124,
            "range": "+/- 96.8%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationCount",
            "value": 391,
            "range": "+/- 52%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-None] / JIT compilationSumMs",
            "value": 1239.323,
            "range": "+/- 31.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitCount",
            "value": 0,
            "range": "+/- 136.9%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / ClassInitSumMs",
            "value": 0,
            "range": "+/- 158.2%",
            "unit": "ms"
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationCount",
            "value": 66,
            "range": "+/- 55.7%",
            "unit": ""
          },
          {
            "name": "StartupBenchmark.startup[WARM-BaselineProfile] / JIT compilationSumMs",
            "value": 426.079,
            "range": "+/- 74.7%",
            "unit": "ms"
          }
        ]
      }
    ]
  }
}