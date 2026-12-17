window.BENCHMARK_DATA = {
  "lastUpdate": 1797494197699,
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
      }
    ]
  }
}