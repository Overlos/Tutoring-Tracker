# Walkthrough - Unpaid Packages & Payments Integration

Integrated unpaid packages into the Payments/Due section and ensured tuition is deducted from packages even if unpaid.

## Changes Made

### Unpaid Package Financial Rules (`Entities.kt`, `Repository.kt`, & `DueScreen.kt`)
- **StudentPackage.paid Flag**: Added `paid` boolean attribute to track package payment status.
- **Unpaid Packages in Due Section**: Unpaid packages contribute to `totalAmountDue` and appear prominently in the Payments/Due section with a "Mark Paid" action button.
- **FIFO Package Deduction**: Tuition lessons are deducted from active packages in FIFO order regardless of whether the package has been paid for yet.

## Verification Results

### Automated Tests
- Gradle build: `app:assembleDebug` completed successfully.
- Unit tests: `:app:testDebugUnitTest` passed successfully (`1 passed, 0 failed`).
