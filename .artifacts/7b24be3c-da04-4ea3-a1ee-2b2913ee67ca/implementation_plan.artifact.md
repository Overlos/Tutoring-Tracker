# Unpaid Packages in Payments & FIFO Deduction

Ensure packages and lessons follow exact financial rules:
1. **Unpaid Packages in Payments (Due Section)**: Unpaid packages (whether completed or not) are listed in the Payments/Due section and contribute to the total amount due.
2. **FIFO Tuition Deduction**: Tuition lessons are deducted from active packages in FIFO order, even if the package has not been paid for yet.
3. **Paid Packages**: Listed in active package credits until exhausted.
4. **Student / Family Summary**: Always list everything comprehensively in `StudentDetailScreen`.

## User Review Required

> [!IMPORTANT]
> **Package Financial Rules**:
> - `StudentPackage` includes a `paid` boolean flag.
> - Unpaid packages contribute to `totalAmountDue` and appear in the Payments/Due screen.
> - Lessons consume package credits in FIFO order regardless of payment status.

## Proposed Changes

### Data Layer (`com.example.tutoringtracker.data`)

#### [MODIFY] [Entities.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/data/Entities.kt)
- Add `paid: Boolean = true` to `StudentPackage`. Increment DB version to 8.

#### [MODIFY] [Repository.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/data/Repository.kt)
- Update package consumption to deduct from active packages regardless of payment status.

### UI Layer (`com.example.tutoringtracker.ui`)

#### [MODIFY] [DueScreen.kt](file:///C:/Users/andre/AndroidStudioProjects/TutoringTracker/app/src/main/java/com/example/tutoringtracker/ui/DueScreen.kt)
- Include unpaid packages in `totalAmountDue` and display them in the Payments/Due section with a "Mark Paid" action.

## Verification Plan

### Automated Tests
- Run unit tests: `./gradlew :app:testDebugUnitTest`.

### Manual Verification
- Purchase an unpaid package, verify it appears in the Payments/Due screen and contributes to total due.
- Complete lessons and verify tuition is deducted from the unpaid package in FIFO order.
