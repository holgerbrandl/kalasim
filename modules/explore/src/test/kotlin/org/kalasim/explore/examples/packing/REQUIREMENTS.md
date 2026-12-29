# Packing station

## Purpose
Decide every 30 minutes how many flex packers to call.

## Process
- Orders arrive all day, with two peaks. Some days are busier than others.
- 3 core packers. Packing takes 6 minutes on average, and never less than 2.
- Up to 4 flex packers. They arrive 15 minutes after the call.

## Objective
Minimize the cost of flex packers (EUR 30/h) and of waiting orders (EUR 9/h each).

## Acceptance
- No order gets lost.
- All policies are compared for the same orders.
- For past shifts, the recorded mean wait is within the 80% prediction interval
  in about 80% of the cases.
