# Predict the Impact of Operational Decisions in Hours, Not Months

*How AI agents turn requirements into validated simulation models. December 20, 2026*


It is 1 pm, and orders are piling up. Do you call in extra people now, or wait and see? If you call too early, they stand idle. If you call too late, the backlog stays with you for the rest of the day.

Operations are full of such decisions: how many people to schedule, which job to run next, when to stop a machine for maintenance. Simulation can answer them by trying each option on a model first. Yet it was rarely used for everyday decisions, because building a model took a specialist weeks or months.

AI agents change this. You state what the model has to do and how you will check it, and an agent builds it, tests it and runs the experiments. A first useful result takes hours.


![The AI-centric modeling process: you provide the requirements, an AI agent builds and extends the model, the analytics and the process around it, and you review the evidence and refine the requirements](2026-12-20-predict-operational-decisions_files/ai_centric_process.png)

!!! abstract "In short"

    * **Building a model becomes a matter of clear requirements.** Knowing the process counts for more than mastering a tool.
    * **Looking ahead can pay off.** In our example, a packing station with invented data, trying each option before deciding cut the cost per shift by 16% compared to the best simple rule.
    * **Trust has to be earned with your own data.** A model can run perfectly and still be wrong. Compare its predictions with what really happened before you rely on it.
    * **People stay in charge.** Changes are reviewed and approved, and automation grows step by step.

What to look for depends on your role:

| If you are... | You will find | Start with |
| --- | --- | --- |
| Operations manager | What it can bring, what it takes, and who stays in control | [What changes](#from-craft-to-requirements), then [where it applies](#where-else-this-applies) |
| Planner or shift lead | How a daily staffing decision is improved, step by step | [The example](#the-example-a-packing-station) |
| Simulation professional | How your work shifts to requirements, validation and experiments | [How the agent works](#the-agent-as-an-analyst), then [validation](#validate-against-history) |
| Responsible for the IT side | How models are changed, approved and run safely | [Running it every day](#gitops-for-predictive-models) |

You do not need to be able to program. There is some code in the example, but the text explains what it does. All results come from [code in the `kalasim` repository](https://github.com/holgerbrandl/kalasim/tree/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/packing) that you, or your agent, can run.

## What changes: from craft to requirements {#from-craft-to-requirements}

Until now, a specialist interviewed the people who know the process, translated what they said into a tool, and came back much later. By then, the question had often changed. With an agent, you refine the requirement and get a new model.

| | Model building as a craft | Model building as a requirements process |
| --- | --- | --- |
| Main work | Translating a process into a tool | Stating what must be true, and checking it |
| Key skill | Mastering the tool | Knowing the process |
| Who can drive it | A few specialists | Whoever owns the decision |
| A change of mind | Expensive, so it is avoided | Another iteration |
| First useful result | Weeks or months | Hours |
| What is worth keeping | The model | Requirements, tests and data. The model can be rebuilt. |

For our packing station, the requirements fit on half a page. They are kept [next to the code](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/packing/REQUIREMENTS.md), so that an agent can work against them:

```markdown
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
```

The last section matters most. A requirement without an acceptance criterion is a wish, for people and for agents.

### Hours, with some conditions

The example in this article, including the model, its tests, a backtest, and the comparison of policies, was built by an agent in less than an hour, including a detour we will get to. Your first model will be more complex, but the order of magnitude is realistic for the *modeling* part. In a [benchmark from November 2026](https://arxiv.org/abs/2611.10602), an agent needed a median of about two minutes per valid model for textbook-sized manufacturing tasks. In the same study, agents rebuilt a published model of an industrial welding workshop, and ran the studies with it, in about 14 minutes with a general-purpose language, and in one and a half to three hours in a 3D simulator.

What agents do not speed up is everything around the model: getting access to data, agreeing on the objective, and earning trust. If your data is ready, plan for hours. If it is not, start there.

### What stays with you

Agents can carry out each technical step from question to controller. Some parts of the work are not technical, though:

| Step | The agent | You |
| --- | --- | --- |
| Require | Asks questions, points out gaps and contradictions | Know the process, the objective and the constraints |
| Build | Writes and refactors model and tests | Check that the assumptions match your process |
| Validate | Compares predictions with history | Provide the data, judge whether it is good enough |
| Experiment | Runs scenarios, tunes and compares policies | Choose between the options |
| Operate | Predicts, recommends, monitors deviations | Set limits, approve changes, own the outcome |

The same benchmark shows why this matters. The agent built valid models in 93 of 108 attempts. Every failure that was not caused by a usage limit was *silent*: the model was built and ran, but gave a wrong answer. Checking that a model runs caught none of these errors, and checks of its behavior caught about half.

## Do I need to be a programmer? {#a-lower-technical-barrier}

Many simulation tools are visual: you drag blocks onto a canvas, connect them, and fill in dialogs. This made simulation accessible to people who do not program, and it still has clear strengths. A layout on a screen is easy to discuss, animation helps to spot mistakes, and ready-made libraries cover many standard situations.

The barrier did not disappear, however. It moved into hundreds of dialogs, tool-specific scripting for everything the blocks do not cover, and licenses for each person who wants to look at the model. Code had the opposite problem: it can express anything, but you had to be able to write it.

Agents change this balance. You state requirements in your own words, and *reading* a model is much easier than writing it:

| | Visual modeling | Code with an AI agent |
| --- | --- | --- |
| Getting started | Learn the tool and its blocks | Write down the requirements |
| Unusual logic | Scripts attached to blocks | Same language as the rest of the model |
| Reviewing a change | Often by opening both versions and comparing dialogs | Line by line, with a reason for each change |
| Automated tests and experiments | Depends on the tool and license | Part of the normal toolchain |
| Discussing a layout | **Strong**: the model is the picture | Needs a separate visualization |
| Tracing how a model was built | **Strong**: limited set of known blocks | Needs readable code, tests and history |

The last row deserves attention. The authors of the benchmark above argue that a model assembled from known building blocks is easier to inspect than a thousand lines of generated code. That is a fair point, and a reason to keep models small and to use a modeling language that reads like the process, instead of letting an agent write a simulation engine from scratch each time.

The two approaches also combine well. An agent can add an [animation](../animation.md) or a chart to a coded model when a picture is needed.

## Step by step: staffing a packing station {#the-example-a-packing-station}

Let us build what the requirements above describe. A shift takes ten hours, and we charge another EUR 1 for each order still waiting at the end.[^costs] The prompts below are condensed versions of what you could ask an agent.

### Step 1: From requirements to a model

> *Build a model for these requirements. Put all assumptions in one place, and tell me what is missing or ambiguous.*

The core of the model is the life of an order:

```kotlin
class Order(val station: PackingStation, val packingTime: Duration) : Component() {
    val arrival = now

    override fun process() = sequence {
        station.arrived++
        station.waiting += this@Order
        request(station.packers) {
            station.waiting -= this@Order
            station.finishedWaits += station.minutesSince(arrival)
            hold(packingTime)
        }
        station.packed++
    }
}
```

An order arrives, waits, requests a packer, is packed, and is done. You do not need to know Kotlin to notice if a step is missing, such as a quality check before shipping.

The assumptions are collected in one class, `StationConfig`, which can be reviewed by someone who never looks at the rest:

```kotlin
data class StationConfig(
    val corePackers: Int = 3,
    val maxFlexPackers: Int = 4,
    val callLeadTime: Duration = 15.minutes,
    val decisionInterval: Duration = 30.minutes,
    val flexCostPerMinute: Double = 0.5,
    val waitCostPerMinute: Double = 0.15,
    /** Forecast orders per minute, by hour of the shift. */
    val forecast: List<Double> = listOf(0.4, 0.4, 0.7, 0.7, 0.4, 0.4, 0.8, 0.8, 0.4, 0.3),
    // ...
)
```

### Step 2: From acceptance criteria to tests

> *Which checks would reveal that this model is wrong, even though it runs?*

This is the most valuable question to ask, because of the silent errors mentioned above. The example has five [tests](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/packing/PackingStationTest.kt):

* Each order that arrived is either packed, being packed or waiting.
* The same random seed gives exactly the same shift.
* Some shifts are busier than others, as required.
* With a single packer and constant demand, the mean wait matches the result known from [queueing theory](https://en.wikipedia.org/wiki/Pollaczek%E2%80%93Khinchine_formula), here 6.5 minutes, within 5%.
* Calling packers in response to the queue is cheaper than any fixed crew.

The third test has a history. It was missing at first, and the other four passed. The model claimed that days differ, but because of a subtle mistake in the random numbers, demand was almost identical on all of them. The comparison of policies looked entirely plausible, and was wrong. The mistake only surfaced when the backtest [described below](#validate-against-history) reported waits that did not fit the earlier results. We fixed it, turned the requirement into a test, and repeated all experiments. This took minutes, but it needed a second, independent look at the numbers.

These tests show that the model does what the requirements say. Whether the requirements describe *your* packing station is a different question.

### Step 3: Let the agent experiment

> *Compare simple policies. Tune them on one set of shifts, and report the results for another one.*

We compare three kinds of simple policies:

* **Fixed**: the same number of flex packers during the entire shift.
* **Reactive**: one flex packer for each *k* waiting orders.
* **Timetable**: enough packers for the forecast demand, regardless of the queue.

The agent simulates 200 shifts for each of 17 variants to find the best setting. All 3,400 shifts, plus the test shifts, take about ten seconds on a laptop:

| Best setting per policy | Mean cost per shift | Mean wait | Flex hours |
| --- | ---: | ---: | ---: |
| Three core packers only | EUR 2,721 | 49.8 min | 0.0 |
| Fixed: 2 flex packers | EUR 806 | 4.0 min | 19.5 |
| Timetable: 80% target load | EUR 645 | 1.3 min | 19.0 |
| Reactive: one per 3 waiting orders | EUR 636 | 5.7 min | 11.3 |

The timetable was not part of the first version of this comparison. It was added because the predictive controller in the next step uses the forecast as well, and beating only policies *without* a forecast would have been too easy. Ask your agent which obvious competitor is missing. It is a quick way to find out how much a result is worth.

### Step 4: Look ahead before deciding

Each of the simple policies ignores something. The reactive one does not see the next peak coming, and the timetable does not notice that today is a quiet day. What if the shift lead could try each option first?

> *Every 30 minutes, simulate each crew size from the current state of the station in several possible futures. Call the crew with the lowest expected cost.*

This is what [speculative exploration](../exploration.md) is made for. The running simulation branches into alternative futures, and continues with the best decision:

```kotlin
val candidates = (0..station.config.maxFlexPackers).flatMap { flex ->
    (1L..futures).map { Candidate(flex, it) }
}

val outcomes = explore(candidates) { (flex, future) ->
    // Do not peek: replace the actual demand by a sample from the forecast.
    station.demand.setSeed(mixSeed(-future))
    station.demandLevel = 1.0

    staff(flex)
    repeat(2) { staff(station.reactiveCrew(ordersPerPacker)) }
    station.result().cost
}
```

Each branch starts with the orders that are waiting right now. It calls the candidate crew for the next 30 minutes, falls back to the reactive rule for another hour, and reports the cost. There are five crew sizes and six futures, hence 30 branches per decision.

Note the first two lines of the branch. Without them, the controller would see the *actual* future demand, and the results would be excellent and meaningless. This is another silent error, and one worth looking for in every predictive model.

```mermaid
flowchart LR
    S[Current state<br>of the station] --> C0[0 flex packers]
    S --> C1[1 flex packer]
    S --> C2[...]
    S --> C4[4 flex packers]
    C0 --> E[Compare mean cost<br>over 6 futures]
    C1 --> E
    C2 --> E
    C4 --> E
    E --> D[Call the best crew]
    D -->|30 minutes later| S
```

We tested the controller on 20 shifts that were not used for tuning:

| Policy | Mean cost per shift | Mean wait | Flex hours |
| --- | ---: | ---: | ---: |
| Fixed: 2 flex packers | EUR 844 | 4.5 min | 19.5 |
| Reactive: one per 3 waiting orders | EUR 672 | 6.1 min | 11.6 |
| Timetable: 80% target load | EUR 661 | 1.6 min | 19.0 |
| **Predictive** | **EUR 552** | 3.5 min | 11.8 |

The predictive controller is 16% cheaper than the best simple policy. It needs about as few flex hours as the reactive policy, but uses them at the right time. On average it saves EUR 109 per shift compared to the timetable, with a 95% confidence interval from EUR 56 to EUR 162.

It did not win every time, though. The timetable was cheaper in 3 of the 20 shifts, and these were the three busiest ones. The controller assumes a normal day in its predictions, so it most likely calls too few packers on unusually busy ones. This points directly to the next refinement: estimate the level of the day from the orders received so far. The [figures at the end](#model-insights) show both effects.

### Step 5: Ask why

A prediction is easier to accept if it can be explained. Here are two decisions from the first test shift, with the expected cost of the shift up to the end of the 90-minute lookahead:

| Flex packers | 60 minutes into the shift | 120 minutes into the shift |
| ---: | ---: | ---: |
| 0 | **EUR 46.3** | EUR 137.6 |
| 1 | EUR 49.9 | EUR 124.9 |
| 2 | EUR 58.3 | **EUR 121.6** |
| 3 | EUR 72.8 | EUR 128.4 |
| 4 | EUR 87.6 | EUR 140.3 |

After 60 minutes, extra packers would mostly be idle. An hour later the first peak begins, and two of them pay off. The table also shows that calling just one would cost only slightly more, so it is not a decision to argue about.

Every run is recorded, and can be [replayed](../exploration.md#7-execution-journal-and-deterministic-replay) step by step in a debugger. We recorded the shift on Linux and replayed it on Windows, with an identical result. An agent can use the same recording to answer "why did you call two packers?" with evidence instead of a plausible story.

!!! note "Exploration is experimental"

    The module is optional, needs Linux or WSL and a specific JDK, and has to be built from source at the time of writing. The model, the tests and the simple policies run on any regular JVM.

## What the agent does in between {#the-agent-as-an-analyst}

The steps above may look like a sequence of prompts and answers. In fact, most of the work happens in between, because an agent can *run* what it builds. It compiles the model, executes experiments, reads the results, forms a hypothesis about what is odd, and changes the model or asks you about the requirement. It repeats this until the acceptance criteria are met.

```mermaid
flowchart LR
    Q[Requirements] --> B[Build or refine<br>the model]
    B --> R[Run tests and<br>experiments]
    R --> A[Analyze:<br>what does not fit?]
    A -->|Mistake in the model| B
    A -->|Gap in the requirements| Y[Ask the<br>process owner]
    Y --> Q
    A -->|Criteria met| D[Result with<br>evidence]
```

This is how the example in this article came about. A few iterations were:

| Observation | Conclusion of the agent | Refinement |
| --- | --- | --- |
| The predictive controller was only compared with policies that ignore the forecast | The comparison is unfair | Added the timetable policy |
| The backtest reported a mean wait of about 1 minute, where earlier runs with the same crew size had 5.7 minutes | Both cannot be right | Checked how demand varies between shifts |
| The demand level was the same for almost all shifts | The requirement "some days are busier" is violated | Fixed the random numbers, added a test |
| With the fix, the reactive policy was best at 3 orders per packer instead of 2 | Settings tuned with the wrong model are obsolete | Repeated all experiments |

Industrial engineers will recognize the pattern. Define the problem, measure, analyze, improve, and control the result: it is the improvement cycle they have always used. What changes is the cost of an iteration. If it takes minutes, you can afford to question a result that looks fine, try the policy that is probably worse, or start over with a better requirement.

It also shows where you are needed. An agent can detect that two numbers contradict each other. It cannot know that packers have to fetch cartons, unless you or your data say so. Ask it to report open questions and discarded results, and not only the final answer.

## Can I trust it? Validate against history {#validate-against-history}

A model earns trust by predicting what has already happened. This is the step that separates a demo from a tool for decisions, and it should not be skipped because building the model was so easy. The approach is well established. Sargent's [overview of validation techniques](https://www.informs-sim.org/wsc05papers/014.pdf) describes it as *historical data validation*: build the model with one part of the data, and test it with the rest.

### Capture what happens

You need less than you may think, but it has to be recorded consistently. A list of events is enough for a start:

| Field | Example | Needed for |
| --- | --- | --- |
| Case | Order `A-1042` | Following an order through the process |
| Activity | `arrived`, `packing started`, `packed` | Separating waiting from working |
| Timestamp | `2026-11-03T14:07:31Z` | Arrival patterns, durations, waits |
| Resource | Packer 3 | Capacity, skills, shift plans |
| Attributes | 7 items, fragile | Explaining why durations differ |
| **Decisions** | 2 flex packers called at 14:00 | Reproducing the past, and comparing with alternatives |

Decisions are the field most often missing. Without them, you cannot tell whether a queue was short because demand was low or because someone had called for help.

In many cases, the events already exist somewhere. These open standards and tools help to collect them:

| Source of events | Standards and tools |
| --- | --- |
| Business systems (orders, warehouse, tickets) | [Debezium](https://debezium.io/) streams changes from databases, without changing the application |
| Machines and production lines | [OPC UA](https://opcfoundation.org/) for access to machine data, [Sparkplug](https://sparkplug.eclipse.org/) for consistent data via MQTT |
| Goods in supply chains | [EPCIS](https://ref.gs1.org/standards/epcis), a GS1 standard for what happened to an object, when, where and why |
| Hospitals | [HL7 FHIR](https://hl7.org/fhir/) for exchanging clinical and administrative data |
| Software and services | [OpenTelemetry](https://opentelemetry.io/) for traces, metrics and logs |
| Exchange format for event logs | [OCEL 2.0](https://www.ocel-standard.org/), for events that relate to several objects such as order, parcel and truck |
| Process discovery and analysis | [PM4Py](https://github.com/process-intelligence-solutions/pm4py), open-source process mining in Python |
| Storage and queries | [DuckDB](https://duckdb.org/) for event logs in files, without a server |

Process mining is a good partner for simulation. It shows how the process *really* runs, including the shortcuts nobody mentions in an interview, and so helps to correct the requirements before the model is built.

If nothing is recorded yet, begin with three timestamps per order. A few weeks of simple but complete data are more useful than years of data with gaps. If people can be identified from the data, clarify data protection and involve employee representatives first.

### Compare in small steps

> *Here is an export of our order events since September. Use September and October to estimate the inputs. Then predict November, and show me where the model is wrong.*

1. **Check the data.** Look for missing events, wrong time zones and orders that were packed before they arrived.
2. **Check the inputs.** Compare arrival patterns and durations with the assumptions in the requirements.
3. **Replay the past.** Feed the recorded arrivals and decisions into the model, and compare waits and throughput with the records.
4. **Compare ranges, not just averages.** Simulate each shift many times. If the model is right, about 80% of the recorded values are within its 80% prediction interval.
5. **Use data the model has not seen.** Keep the most recent weeks aside. A model that was tuned to a period will always look good in it.
6. **Do not stop.** Repeat the comparison each week, as processes change.

```mermaid
flowchart LR
    E[Recorded events] --> I[Older data:<br>estimate inputs]
    E --> H[Recent data:<br>kept aside]
    I --> M[Model]
    H -->|Arrivals and decisions| M
    M --> P[Predicted waits]
    H -->|Recorded waits| C{Do they match?}
    P --> C
    C -->|No| R[Refine requirements]
    R --> M
    C -->|Yes| U[Use for decisions]
```

### What a backtest reveals

We tried this with [60 past shifts](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/packing/PackingBacktest.kt), and simulated each of them 100 times with the recorded arrivals. Our station does not exist, so the history is synthetic as well. This has an advantage: we can choose whether the model is right. In the first case, packing takes six minutes in reality, as the model assumes. In the second case it takes 6.6 minutes, for example because nobody mentioned the time to fetch cartons:

| Actual packing time | Recorded mean wait | Predicted mean wait | Shifts within the 80% interval |
| ---: | ---: | ---: | ---: |
| 6.0 min, as assumed | 3.8 min | 4.0 min | 50 of 60 (83%) |
| 6.6 min | 7.2 min | 4.0 min | 18 of 60 (30%) |

An error of just 10% in one input nearly doubles the actual wait compared to the prediction. Nobody would notice this by looking at the model, but the [backtest](#model-insights) leaves no doubt. An agent can then search for the cause in the event log, and propose a corrected requirement.

There is one thing history cannot tell. It contains the outcomes of decisions that were made, and not of those that were *not* made. A good backtest shows that the model understands the process. Whether a new policy keeps its promise has to be confirmed in operation, step by step, [as described below](#from-recommendation-to-automation).

## Running it every day: GitOps for predictive models {#gitops-for-predictive-models}

A predictive model that supports daily decisions is production software, even if it started as a quick question. Its requirements will change often: new packers, new products, a better forecast. Who changed what, why, and did it get better?

[GitOps](https://opengitops.dev/) answers this for infrastructure. The desired state is declared in files, versioned, pulled automatically, and continuously compared with what is actually running. The same principles fit predictive models:

| GitOps principle | For a predictive model |
| --- | --- |
| Declarative | Requirements, model, policy and limits are files in a repository |
| Versioned and immutable | Each recommendation can be traced back to an exact version, and each version can be restored |
| Pulled automatically | The operational service fetches the approved version by itself |
| Continuously reconciled | Predictions are compared with reality, and deviations result in a proposed change |

What runs in operations is then described by a small file. This is a sketch, as the format depends on your platform:

```yaml
# operations/packing-station.yaml
model: packing-station@sha256:4f1c...   # exact build of the approved model
policy:
  type: predictive
  ordersPerPacker: 2
  futures: 6
limits:
  maxFlexPackers: 4
  mode: recommend                       # shadow | recommend | automatic
fallback: timetable                     # used if no prediction is available in time
```

Suppose an agent finds that demand peaks have shifted by an hour. It does not adjust the live system. It opens a pull request:

```mermaid
flowchart LR
    O[Operations data] --> A[Agent detects<br>deviation]
    A --> P[Pull request:<br>requirement and model]
    P --> T[Automated tests<br>and backtest]
    T --> H[Person reviews<br>and approves]
    H --> G[Main branch]
    G --> R[Service pulls<br>approved version]
    R --> O
```

A pipeline runs the tests, the backtest and the comparison of policies for each proposal:

```yaml
# .github/workflows/model.yml
on: pull_request
jobs:
  verify:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: 25 }
      - run: ./gradlew test      # behavior of the model
      - run: ./gradlew backtest  # your own task: predictions for past shifts
      - run: ./gradlew compare   # your own task: old and new policy for the same shifts
```

This has practical advantages, in particular if agents do most of the work:

* **Small, reviewable changes.** "Peak moved from 14:00 to 15:00, expected cost drops by 3%" can be judged in a minute.
* **Agents get the same rules as people.** An agent can propose anything, but it cannot approve its own proposal if the main branch is protected.
* **Parallel ideas.** Several agents can try different policies on separate branches. The same tests decide which are worth a look.
* **Fast recovery.** If a new version disappoints, revert the commit. The previous behavior is back, not just a similar one.
* **An audit trail for free.** Requirement, reason, evidence and approval are stored together.

Visual tools can be put under version control too. The benefit is limited, however, if a model is stored in a format that cannot be meaningfully compared or merged.

### From recommendation to automation

Do not start with a system that acts on its own. Raise the level of automation as evidence accumulates:

1. **Shadow**: the controller predicts, nobody acts on it, and predictions are compared with what happened.
2. **Recommend**: the shift lead sees the recommendation with the predicted costs, and decides.
3. **Automatic within limits**: routine decisions are executed. Everything outside of the limits goes to a person.

`kalasim` provides the simulation and the exploration for this. Connecting it to your live data, estimating the current state, and triggering actions are your integration work, which is also where an agent can help.

## Where else this applies

A packing station is a simple case of a common pattern: limited capacity, uncertain demand, and decisions whose effects show up later. The following table lists typical *starting points*, not reported case studies.

| Area | Decision to look ahead for | What can be optimized |
| --- | --- | --- |
| Manufacturing | Which job next, when to change over or do maintenance | Throughput, tardiness, work in progress |
| Semiconductor fabs | Lot dispatching, tool allocation, queue-time limits | Cycle time, scrap risk, tool utilization |
| Logistics and warehousing | Dock assignment, crew size, order release | Waiting, overtime, missed departures |
| Healthcare | Staffing, bed allocation, surgery sequence | Length of stay, overtime, cancellations |
| Energy | When to run flexible loads or charge storage | Peak demand, energy cost |
| Service centers | Moving staff between queues, callbacks | Waiting, abandonment, staffing cost |
| Research labs and core facilities | Instrument scheduling, sample batching | Turnaround time, idle instruments, expired samples |
| Clinical studies | Opening sites, visit capacity, drug supply | Recruitment time, supply waste |
| Telescopes and beamlines | Re-planning after weather or downtime | Useful observation time |

Published work shows different parts of the pattern:

* **Semiconductor manufacturing.** In a [panel at the Winter Simulation Conference 2025](https://www.informs-sim.org/wsc25papers/inv161.pdf), experts describe how simulation moved from offline studies towards near-real-time decisions, such as the production schedule for the next four hours, with data pulled automatically from factory systems.
* **Emergency departments.** [Planas et al. (2026)](https://doi.org/10.1007/978-3-032-29924-6_55) use a digital twin, calibrated with historical data from a hospital, to predict overload and search for a better staffing. For a simulated surge of 30 patients, they found that two to three hours remain to act. The benefit was shown in simulation, not in the running hospital.
* **Production and transport.** [Li and Li (2026)](https://arxiv.org/abs/2608.09343) let a language model improve scheduling heuristics by analyzing traces of the worst simulated runs. In a single simulated case, the median improvement over conventional methods was about 14 to 15 points on a scale of 100.

In research, there is another benefit: a model with its assumptions, seeds and history in a repository is a *reproducible* result, which others can check and extend.

### Where to expect improvements

The potential depends on your process, and we would not trust a general percentage. The example does show where to look:

* **From a fixed crew to a simple plan** (EUR 806 to EUR 636 per shift on the tuning shifts): the largest step in our example, and it needs no prediction at run time. Take it first.
* **From a simple plan to prediction** (EUR 661 to EUR 552 per shift on the test shifts): pays off if decisions take effect with a delay, and days differ from each other.
* **From yearly to weekly model updates**: we did not measure this one. It is plausible that it matters most, because outdated assumptions affect every decision.

If a simple rule performs as well as the predictive controller, use the rule. That is a good result as well.

## What to be careful about {#limits}

* **The numbers are for a made-up station.** They show how the method works, not what you will save.
* **The controller had a good forecast.** Its forecast has the right shape, and is only off by the unknown level of the day. This was already enough to lose on the busiest days. With a wrong forecast, the advantage will shrink, or turn into a loss.
* **Prediction takes time.** One decision with 30 branches took about three seconds, using eight parallel processes. That is fine for a decision every half hour, but not for one every second.
* **More agents do not mean more truth.** An agent that writes the model and its tests can make the same mistake twice. Validate with real data, and let someone who knows the process review the requirements.

## Why `kalasim` fits {#why-kalasim}

This section is for those who choose the tools. Agents can work with any simulation framework that is based on code, and popular ones have an advantage: there are more examples to learn from. In the benchmark mentioned above, an agent did very well with a widely used Python library. We have not measured whether agents work better with `kalasim`. We can explain, however, which of its properties helped in the example:

| What the agent has to do | What helps in `kalasim` | What is common elsewhere |
| --- | --- | --- |
| Get quick feedback on mistakes | Kotlin is statically typed, so many mistakes are reported before anything runs | With dynamic languages, they often show up at run time, or not at all |
| Get units right | Durations have units: `hold(15.minutes)` | Plain numbers, with the unit in a comment or in someone's head |
| Stay close to the requirements | [Process descriptions](../component.md) with `request`, `hold` and `wait`, and rich [resource](../resource.md) semantics | Event handlers, or basic primitives that each model has to extend |
| Find out what happened | [Events](../events.md) and [metrics](../monitors.md) are recorded for components and resources | Logging and statistics written for each model |
| Compare policies in a fair way | Randomness belongs to the simulation, and runs are repeatable | Often possible, but left to the modeler |
| Look ahead from the current state | [`explore()`](../exploration.md) branches a running model, including orders in progress | Copying or rebuilding the state by hand, or restarting from the beginning |
| Explain a decision | Recorded explorations can be replayed in a debugger | Rerunning and adding print statements |

The last two rows matter most for predictive operations. The model that was validated is also the model that looks ahead. There is no second, simplified version for decisions that could drift away from the first one.

None of this prevents silent errors. The mistake with the random numbers was made with `kalasim` as well: the first random numbers for neighboring seeds such as 1, 2 and 3 are almost the same, which is a property of the random generator of the JDK, and seeds have to be mixed to avoid it. Good tools make the loop faster, but the acceptance criteria make it converge.

## How to start {#getting-started}

1. Pick one recurring decision that people currently make by experience.
2. Check which events are recorded, and close the gaps. This takes the longest, so start early.
3. Write down purpose, process, objective and acceptance criteria. Ask your agent what is missing.
4. Let the agent build the model and the tests, and validate it with data it has not seen.
5. Compare simple policies. Look ahead only if they leave something to gain.
6. Put everything in a repository from day one, and let changes arrive as pull requests.

The [setup](../setup.md) guide explains how to add `kalasim` to a project, and the [examples](../examples.md) are good material for you and your agent. We would love to hear what you build in the [discussion forum](https://github.com/holgerbrandl/kalasim/discussions).

## The model in pictures {#model-insights}

Three figures summarize what we learned from the packing station.

**What happens during a shift?** The reactive policy calls packers once the queue is already long, and the timetable keeps people at the station even if there is little to do. The predictive controller starts to add packers as the peak begins, and sends them home soon after. This shift cost EUR 696 with the reactive policy, EUR 627 with the timetable, and EUR 554 with the predictive controller.

![Waiting orders and flex packers during one shift, for the reactive, timetable and predictive policy](2026-12-20-predict-operational-decisions_files/shift_timeline.png)

**When does looking ahead pay off?** In most shifts, the predictive controller is the cheapest. On the two quietest days the reactive policy is at least as good, and on the three busiest ones the timetable wins, because the controller expects a normal day.

![Cost per shift by number of orders, for the three policies](2026-12-20-predict-operational-decisions_files/cost_by_demand.png)

**Can the model be trusted?** If the assumptions are right, most recorded waits are within the predicted range. If packing takes just 10% longer than assumed, most of them are above it.

![Recorded waits and prediction intervals of the backtest, with a right and a wrong assumption](2026-12-20-predict-operational-decisions_files/backtest.png)

`kalasim` records queues, capacities and states while a model is running, so a first plot often takes a single line:

```kotlin
station.packers.requesters.queueLengthTimeline.display()
```

The figures above were created with [kravis](https://github.com/holgerbrandl/kravis), one of the supported [visualization](../visualization.md) libraries. Their [source code](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/packing/PackingPlots.kt) is part of the example.

## How we work: requirements in, evidence out {#how-we-work}

*Added on December 29, 2026*

The process in this article is also how we now develop our examples, and the articles about them. The maintainer provides the requirements. The agent, in our case Claude, builds and extends three things that belong together:

* **The model**: code, assumptions and tests.
* **The analytics**: experiments, independent checks and figures.
* **The process around it**: how the model is run and replayed, and how it is documented.

The [parcel hub](../examples/parcel_hub.md) is a recent example. A chute of a sorting hub fails, and a controller explores nine possible futures before it responds. These requirements, slightly condensed, were enough to extend it:

| Requirement of the maintainer | What the agent did |
| --- | --- |
| *Include chute C in the model.* | Extended the model, and scaled the shared capacity to the additional parcels. Reported this as its own assumption, to be confirmed. |
| *Use the same structure as the other examples.* | Restructured how the example is launched and replayed, and updated the documentation that refers to it. |
| *Shorten the page, and add a summary.* | Rewrote the page, and recomputed all numbers for the new model. A second, independent implementation gave the same results. |
| *Show data from a simulation run.* | Noticed that runs only recorded totals. Extended the model to record the load of the hub over time, ran the exploration, replayed it with an identical result, and created the figure. |

None of the requirements says *how*. The last one is typical: a request for a figure turned into a change of the model, a new run and a new analysis, because the agent can work on all of them.

The maintainer still decides what is worth building, whether an assumption is acceptable, which runs are started, and what is published. Changes are reviewed before they are committed.

---

*This article was written by an AI (Claude), with some help from the maintainer of the `kalasim` repository. The AI also wrote the example model and its tests, and ran the experiments behind the reported results.*

[^costs]: All parameters are invented for this example. The end-of-shift charge is also applied at the end of each lookahead.
