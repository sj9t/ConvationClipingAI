# Contributing to Convation Cliping AI

Thank you for helping build an open-source, offline-first Android video clipping studio.

## Core Principles

1. **Real implementations only**: Do not merge mock AI outputs, placeholder scores, or fake downloaders. Every pipeline feature must work on actual video files.
2. **Phase order**: Follow the 10-phase roadmap in `README.md`.
3. **Offline & privacy first**: No mandatory cloud APIs, telemetry, ads, or accounts.
4. **License hygiene**: Prefer Apache-2.0 / MIT / BSD / LGPL-compatible dependencies. Always verify the exact upstream license of any model checkpoint or native library before adding it.
5. **Memory safety on Android**: Target 8GB RAM devices cleanly by avoiding simultaneous model loading and disposing media resources reliably.

## Submitting Changes

- Keep Kotlin code formatted according to `kotlin.code.style=official`.
- Add JVM unit tests in `app/src/test/` for domain logic, scoring math, and formatters.
- Verify `gradle testDebugUnitTest` and `gradle assembleDebug` pass in CI before merging.
