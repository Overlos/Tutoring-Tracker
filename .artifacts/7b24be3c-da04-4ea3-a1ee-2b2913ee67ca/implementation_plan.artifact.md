# Code Simplification and Cleanup Plan

This plan outlines the refactoring steps to simplify, compact, and clean up warnings across the codebase of Tutoring Tracker.

## User Review Required

> [!IMPORTANT]
> Unused helper functions and methods (such as unused repository/viewmodel functions and extension functions like `usesPackageCredit()`, `shareStatementPdf()`) will be removed to keep the codebase lean and compact.

## Open Questions

- None. All refactoring targets identified static analysis warnings, unused code, and readability improvements.

## Proposed Changes

### Data & Utility Layer
- [MODIFY] [PackageAllocator.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/data/PackageAllocator.kt): Remove unused `usesPackageCredit()`, simplify type arguments and sequences.
- [MODIFY] [Balances.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/data/Balances.kt): Fix destructuring warning.
- [MODIFY] [DefaultTariffs.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/data/DefaultTariffs.kt): Add missing trailing comma.
- [MODIFY] [Entities.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/data/Entities.kt): Clean up formatting warnings and trailing commas.
- [MODIFY] [BackupManager.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/data/BackupManager.kt): Remove unused `context` parameter in `resetInstance`.
- [MODIFY] [Repository.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/data/Repository.kt): Remove unused DAO wrapper methods if unreferenced, clean up warnings.

### Notifications & Widgets
- [MODIFY] [DailyWorker.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/notif/DailyWorker.kt): Remove unused `e` parameter in catch block.
- [MODIFY] [Notifications.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/notif/Notifications.kt): Add missing trailing comma, clean up filter expressions.
- [MODIFY] [LessonWidgetProvider.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/widget/LessonWidgetProvider.kt): Add trailing comma, clean up collection operations.

### UI & ViewModel Layer
- [MODIFY] [MainActivity.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/MainActivity.kt): Add clarifying parentheses for permission check expression.
- [MODIFY] [TutoringApp.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/TutoringApp.kt): Specify parameter name for boolean literal and add trailing comma.
- [MODIFY] [StatementPdf.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/ui/StatementPdf.kt): Remove unused `shareStatementPdf`, simplify string templates and parentheses.
- [MODIFY] [Labels.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/ui/Labels.kt): Fix `@StringRes` parameter target warning.
- [MODIFY] [MainViewModel.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/ui/MainViewModel.kt): Remove unused properties/methods and convert legacy delay to Duration.
- [MODIFY] [SettingsScreen.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/ui/SettingsScreen.kt): Clean up boolean literals and trailing commas.
- [MODIFY] [TariffsScreen.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/ui/TariffsScreen.kt): Clean up trailing commas and expressions.

## Verification Plan

### Automated Tests
- Run unit tests and instrumentation tests via `gradle_build("app:testDebugUnitTest")`.
- Run build via `gradle_build("app:assembleDebug")`.
- Run lint via `gradle_build("app:lintDebug")`.

### Manual Verification
- None required (pure code cleanup and warning resolution with full test coverage).
