# Agentic Simulation Development: From Requirements to Evidence

*A step-by-step guide for people who know their process. December 29, 2026*

How many machines do we need? What happens if orders grow by 20%? Is a second shift worth it? A simulation model can answer such questions before you spend money. You try the options on a model, and not on your business.

Building such a model used to take a simulation specialist. With an AI agent, it takes someone who knows the process: **you**. This guide shows how to get from a question to a tested model, with a template to start from.

![The AI-centric modeling process: you provide the requirements, an AI agent builds and extends the model, the analytics and the process around it, and you review the evidence and refine the requirements](2026-12-29-agentic-simulation-development_files/ai_centric_process.png)

!!! abstract "In short"

    * **Describe your process in [eight steps](#describe-your-process).** The template asks the questions, and Claude can interview you.
    * **Start simple, and add detail in [four levels](#describe-a-process)**, as far as your decision needs it.
    * **Claude builds the model.** It has to study the `kalasim` examples first, and turns your checks into tests.
    * **The results come as [tables, Excel files and charts](#analyze-the-results)**, so that you can check and share them.
    * **You judge the evidence.** A model that runs can still be wrong.

## Get the template {#getting-started}

The [kalasim starter](https://github.com/holgerbrandl/kalasim-starter) is a small project with everything you need: a form for your process, rules for the agent, and an example model with tests and an analysis.

```bash
git clone https://github.com/holgerbrandl/kalasim-starter.git my-model
cd my-model
git remote remove origin

./gradlew test   # all tests should pass
./gradlew run    # simulates the example, and writes tables and charts to results/
```

You need Git, and Java 17 or higher. On Windows, use `gradlew.bat`. Then open [Claude Code](https://claude.com/claude-code) in the new directory. Whenever you do not know how to continue, ask *What is the next step?* The rules in the template tell Claude how to find out.

## Step 1: Describe your process {#describe-your-process}

This is the most important step, and it is yours. The file [`REQUIREMENTS.md`](https://github.com/holgerbrandl/kalasim-starter/blob/main/REQUIREMENTS.md) guides you through eight questions, each with an example. Here they are answered for a bank that thinks about a second ATM:

| | Question | Answer for the ATM |
| --- | --- | --- |
| 1 | **Purpose:** What do you want to decide? | How many ATMs to install |
| 2 | **Process:** What happens, from start to end? | A customer arrives, waits for a free ATM, withdraws money, and leaves |
| 3 | **Entities:** Who or what moves through the process? | Customers |
| 4 | **Resources:** What do they have to wait for? | One ATM, first come, first served |
| 5 | **Decision variables:** What can you change? | The number of ATMs: 1, 2 or 3 |
| 6 | **Numbers:** How much, how long, how often? | A customer every 10 minutes, 6 minutes per withdrawal, both on average and at random |
| 7 | **Objective:** What is a good result? | Less than 5 minutes of waiting on average, with as few ATMs as possible |
| 8 | **Checks:** How will you notice that the model is wrong? | Nobody gets lost, and a second ATM reduces the wait |

Some advice from practice:

* **Start with the decision, not with the process.** The purpose tells you what to leave out. For the number of ATMs, it does not matter what customers do with their money.
* **Separate what you can change from what is given.** The number of ATMs is a decision variable. The number of customers is not.
* **Say how much a number varies.** Queues are caused by variation. If a customer arrived *exactly* every 10 minutes and needed *exactly* 6, nobody would ever wait.
* **Do not skip the checks.** A requirement without a check is a wish, for people and for agents.
* **"I don't know" is a good answer.** It ends up in the list of open questions, and not as an invented number in the model.

You can fill in the file yourself, or let Claude interview you:

```text
Go through REQUIREMENTS.md with me, one step at a time. Ask one question at
a time, in plain language, and write down my answers.

Do not invent numbers. Add everything I cannot answer to "Open questions".
Do not write any code yet.
```

Read the result before you continue. A mistake is cheapest to fix here.

### How to describe a process, from simple to complex {#describe-a-process}

Question 2 is the hardest one, because you know too much. A good description answers four questions for each step:

* **Who or what** does something?
* **With what?** Which people, machines or places are occupied meanwhile?
* **How long** does it take, and how much does that vary?
* **What happens next?** If it is not always the same: what does it depend on, and how often does each case happen?

The difference is easy to see:

| Too vague | Better |
| --- | --- |
| "Repairs take about an hour." | "Most repairs take 30 to 60 minutes. One in ten takes more than two hours." |
| "Urgent jobs are preferred." | "Urgent jobs go to the front of the queue, but a repair that has started is finished first." |
| "Sometimes a part is missing." | "For 15% of the repairs, a part has to be ordered. It arrives on the next working day. Meanwhile, the mechanic works on something else." |
| "We are flexible in the afternoon." | "If more than eight bikes are waiting at 14:00, the shop manager helps out until closing time." |

You do not have to describe everything at once. As an example, here is a bicycle workshop on four levels. Each level adds to the previous one, and each can answer questions the previous one cannot.

#### Level 1: One queue

> A customer brings a bike. It waits until a mechanic is free, first come, first served. The mechanic repairs it in 45 minutes on average. Then the bike is done.

This is the ATM again, with other names. It is enough to find out *how many mechanics* the workshop needs on a normal day. Always start here, even if your process is much more complex. The model is small enough to compare with a formula, and you see results on the first day.

#### Level 2: Variants and priorities

> There are two kinds of jobs. 70% are inspections, which take 30 to 40 minutes. 30% are repairs, which take 60 minutes on average, sometimes more than two hours. Customers who commute by bike pay extra, and their bikes go first. A job that has started is not interrupted.

Not all bikes are the same anymore. This level answers questions such as *what does the priority service cost the other customers?* List the kinds, their shares, and what is different for each of them: duration, priority or route.

#### Level 3: Several stages, and things that go wrong

> 1. **Reception:** The shop manager inspects the bike in 5 to 10 minutes, and writes down the job.
> 2. **Waiting area:** There is space for 12 bikes. If it is full, customers are sent away.
> 3. **Repair:** One of three mechanics repairs the bike on one of two repair stands. Both are occupied until the repair is done.
> 4. **Missing parts:** For 15% of the repairs, a part has to be ordered. The bike goes back to the waiting area, and the stand is free for another job. The part arrives on the next working day.
> 5. **Test ride:** The shop manager tests each bike for 5 minutes. 5% go back to step 3.
>
> The workshop is open from 9:00 to 18:00. Mechanics take a break of 30 minutes, one after the other. About once a month, a repair stand breaks, and is repaired within a day.

Now several stages compete for the same people and places, and a problem in one of them spreads to the others. Where is the bottleneck? In this workshop it may be the shop manager, who works at the first and the last stage. This level answers questions such as *is a third stand worth it, or a larger waiting area?*

If a description gets this long, a drawing helps. Claude can create one from your text, and you check whether it is right:

```mermaid
flowchart LR
    R[Reception<br>shop manager] --> W[Waiting area<br>12 bikes]
    R -->|Full| X[Sent away]
    W --> M[Repair<br>mechanic and stand]
    M -->|15%: part missing,<br>next working day| W
    M --> T[Test ride<br>shop manager]
    T -->|5%: rework| W
    T --> D[Done]
```

It pays off right away. In the text, a bike goes "back to step 3" after a failed test ride. Does it have to wait again, or does it go first? The drawing sends it to the waiting area. Which one is right, only you can say. And what happens if the waiting area is full by then?

#### Level 4: Rules and decisions

> Each morning at 9:00, the shop manager decides which jobs to promise for today. They know the bikes in the waiting area, the parts that have arrived, and the appointments, but not how many customers will come without one. Today's rule is to promise eight jobs. A broken promise costs a discount of 20 euros.
>
> If more than eight bikes are waiting at 14:00, the shop manager can ask a mechanic to stay until 20:00, which costs 60 euros. Is there a better rule?

On this level, the process contains decisions, and you want to improve the *rule*, and not only the number of mechanics. Describe each decision with four things: **when** it is made, **what is known** at that time, **which options** there are, and **what a wrong decision costs**. What is known matters most. A model that uses the number of customers who will come later finds a brilliant rule that nobody can follow.

The [packing station](2026-12-20-predict-operational-decisions.md) and the [loop sorter](2026-12-20-loop-sorter-case-study.md) are examples of this level.

#### Which level do you need?

Let the decision determine the level, and not the process. For each detail, ask: *could it change my decision?* If not, leave it out, and write down that you did.

| Level | Typical question | What Claude uses in `kalasim` | Example to look at |
| --- | --- | --- | --- |
| 1. One queue | How many do we need? | [Components](../component.md) and [resources](../resource.md) | [ATM queue](../examples/atm_queue.md) |
| 2. Variants | Who should go first? | [Priorities](../resource.md#request-priority) and [honor policies](../resource.md#request-honor-policies) | [Emergency room](../examples/emergency_room.md) |
| 3. Several stages | Where is the bottleneck? | [Several resources](../resource.md#multiple-resources), [states](../state.md) and [interruptions](../component.md#interrupt) | [Machine shop](../examples/machine_shop.md) |
| 4. Rules | Which rule works best? | Decision rules as parameters, tested under the same conditions | [Loop Sorter](../examples/loop_sorter.md) |

Then grow the model step by step. Let Claude build level 1 and check it, before you add level 2. If a result suddenly looks odd, you know which level caused it. Ask for it explicitly:

```text
Our process has level 3. Build level 1 first, and show me its results. Then
add one level at a time, and keep all previous tests. After each level, tell
me whether the answer to our question has changed.
```

If the answer does not change anymore, you can stop.

## Step 2: Let Claude build the model {#build-the-model}

```text
Build the simulation model described in REQUIREMENTS.md, and replace the
ATM example.

First check out the kalasim repository from
https://github.com/holgerbrandl/kalasim, as described in CLAUDE.md. Do not
write kalasim code from memory. Study the examples, tell me which ones are
closest to our process, and follow their structure and style.

Then build the smallest model that answers the question. Turn each check of
step 8 into a test, and run all tests. Finally, list your assumptions, and
the mistakes that the tests would not reveal.
```

The second paragraph matters most. An agent that writes simulation code from memory may mix up versions, or invent functions. The rules of the template ([`CLAUDE.md`](https://github.com/holgerbrandl/kalasim-starter/blob/main/CLAUDE.md)) therefore make it mandatory to check out the [`kalasim` repository](https://github.com/holgerbrandl/kalasim) and to study the examples first. Read which ones Claude has picked. If it wants to model your emergency room like a car wash, you can object before any code exists.

The result follows your eight steps. This is the complete model of the ATM:

```kotlin
/** Decision variables and numbers (steps 5 and 6). */
data class AtmConfig(
    val atms: Int = 1,
    /** Mean time between two customers. */
    val timeBetweenCustomers: Duration = 10.minutes,
    val meanServiceTime: Duration = 6.minutes
)

/** Entity and process (steps 2 and 3): wait for a free ATM, use it for some time, and leave. */
class Customer(val atm: Resource, meanServiceTime: Duration) : Component() {
    val serviceTime = exponential(meanServiceTime)

    override fun process() = sequence {
        request(atm) {
            hold(serviceTime.sample())
        }
    }
}

/** The model. The same seed always gives the same result. */
class AtmQueue(val config: AtmConfig = AtmConfig(), val seed: Int = 42) : Environment(randomSeed = seed) {

    // Resources (step 4)
    val atm = Resource("atm", capacity = config.atms)

    val customers = ComponentGenerator(iat = exponential(config.timeBetweenCustomers), keepHistory = true) {
        Customer(atm, config.meanServiceTime)
    }

    /** Objective (step 7): how many minutes do customers wait on average? */
    val meanWait get() = atm.requesters.lengthOfStayStatistics.statistics().mean
}
```

You do not need to know Kotlin to review it. Compare the `process()` with your step 2: request an ATM, use it for some time, and leave. Is something missing? Then have a look at the numbers in `AtmConfig`, and at the assumptions Claude has added to `REQUIREMENTS.md`. Each of them needs your confirmation.

## Step 3: Check the model {#check-the-model}

Your checks from question 8 are now tests, which run after each change. The example has four of them:

* No customer gets lost: everyone is waiting, being served, or done.
* With one ATM, the mean wait matches the 9 minutes known from [queueing theory](https://en.wikipedia.org/wiki/M/M/1_queue).
* A second ATM reduces the wait.
* The same seed gives the same result, and other seeds do not.

Tests only find the mistakes someone has thought of. So ask for the others:

> *Which mistakes in this model would the tests not reveal?*

## Step 4: Compare your options, and analyze the results {#compare-options}

```text
Compare the options for our decision variables, and report the objective for
each of them. Use the same 20 seeds for each option, and tell me how certain
the result is. Which obvious option is missing?
```

A *seed* determines the random numbers of a run. Each seed is a different series of days, with other customers. If all options face the same ones, the comparison is fair. For the ATM, with 20 runs of 100 days each, the answer is clear:

| ATMs | Mean wait | 95% confidence interval | Utilization |
| ---: | ---: | ---: | ---: |
| 1 | 8.73 min | 8.46 to 9.01 min | 60% |
| 2 | **0.59 min** | 0.57 to 0.60 min | 30% |
| 3 | 0.06 min | 0.057 to 0.063 min | 20% |

Two ATMs are enough to stay below 5 minutes, and a third one is hardly noticed. Note that one ATM is only busy for 60% of the time, and customers still wait for almost 9 minutes. Results like this are why it is worth simulating instead of just dividing demand by capacity.

### Get the results as tables and Excel files {#analyze-the-results}

A summary is not enough to convince a colleague, or to notice that something is odd. So ask for the data behind it:

```text
Export the results with Kotlin DataFrame: one row per option, one row per
run, and one row per entity. Write CSV files, and one Excel workbook with a
sheet per table.
```

There is no need to count anything in the model, because `kalasim` records each use of a [resource](../resource.md#monitors). With [Kotlin DataFrame](https://kotlin.github.io/dataframe/), these records become a table. Each row is described by a small class:

```kotlin
/** One row per customer who has been served. */
data class Visit(
    val atms: Int, val customer: String, val arrivalHour: Double,
    val wait: Double, val service: Double
)

private fun AtmQueue.toVisits() = atm.activities.map {
    Visit(
        config.atms, it.requester.name,
        arrivalHour = (it.requested - startDate).toDouble(HOURS),
        wait = (it.honored - it.requested).toDouble(MINUTES),
        service = (it.released - it.honored).toDouble(MINUTES)
    )
}
```

The runs are collected in the same way, with one `Run` each. The summary groups them by option, and calculates the confidence interval:

```kotlin
val summary = runs.groupBy("atms").aggregate {
    val mean = mean("meanWait")
    val margin = tQuantile(count()) * std("meanWait") / sqrt(count().toDouble())

    count() into "runs"
    mean into "meanWait"
    mean - margin into "lower"
    mean + margin into "upper"
    mean("utilization") into "utilization"
}
```

The export takes one line per table. CSV files are easy to read for other tools, such as R, Python or a BI system. For people, the Excel workbook is more convenient, with one sheet per table. `keepFile` adds a sheet to the existing file, instead of replacing it:

```kotlin
summary.writeCsv(directory.resolve("summary.csv"))
runs.writeCsv(directory.resolve("runs.csv"))
visits.writeCsv(directory.resolve("visits.csv"))

val workbook = directory.resolve("results.xlsx")
summary.writeExcel(workbook, sheetName = "Summary")
runs.writeExcel(workbook, sheetName = "Runs", keepFile = true)
visits.writeExcel(workbook, sheetName = "Visits", keepFile = true)
```

Both need just one dependency, which the template already includes: `org.jetbrains.kotlinx:dataframe`. The complete code is in [`Analysis.kt`](https://github.com/holgerbrandl/kalasim-starter/blob/main/src/main/kotlin/simulation/Analysis.kt).

### Ask questions, and get charts {#visualize-the-results}

Do not ask for "some charts". Ask the questions you would ask a colleague:

```text
Create charts with kandy that answer these questions:
- Which option meets our target, and how much do the runs differ?
- Who is worse off than the average suggests?
- Where is the bottleneck, and when does it build up?

Look at each chart before you show it to me. Tell me in one sentence what it
shows, and what surprised you.
```

[Kandy](https://kotlin.github.io/kandy/) is the plotting library that belongs to Kotlin DataFrame. This is the code of the first chart:

```kotlin
runs.convert("atms").with { label(it) }.plot {
    points {
        x("atms")
        y("meanWait") { axis.name = "Mean wait (min)" }
        color = blue
        size = 3.0
        alpha = 0.5
    }
    hLine {
        yIntercept.constant(TARGET)
        color = gray
        type = LineType.DASHED
    }
    layout {
        title = "How many ATMs keep the mean wait below 5 minutes?"
        subtitle = "One point per simulation run. Dashed line: target."
        xAxisLabel = ""
        size = 700 to 400
    }
}
```

**Which option meets the target?** With one ATM, the runs differ by more than two minutes, but all of them miss the target. With two, all of them meet it:

![Mean wait per simulation run for one, two and three ATMs, compared with the target of 5 minutes](2026-12-29-agentic-simulation-development_files/wait_by_option.png)

**Who is worse off than the average suggests?** With one ATM, 14% of the customers wait for more than 20 minutes, and the unluckiest one of this run waited for 105. With two ATMs, 4% wait for more than 5 minutes:

![Share of customers who wait for more than 5, 10, 20 and 30 minutes, for one, two and three ATMs](2026-12-29-agentic-simulation-development_files/long_waits.png)

**When does the queue build up?** With one ATM, there is no queue for most of the time. Then a few customers arrive shortly after each other, and it takes hours to recover. Nothing went wrong in these hours. It is just chance:

![Number of waiting customers during the first two days, with one ATM](2026-12-29-agentic-simulation-development_files/queue.png)

### Question the result {#sensitivity}

The number of customers was measured, but the 6 minutes per withdrawal were only an estimate. Would you still decide the same if it was wrong?

```text
Which of our estimated numbers has the largest influence on the result?
Vary each of them by 20% in both directions, show the effect in a chart, and
tell me from which value on you would recommend a different option.
```

This tells you where better data is worth the effort. If the decision stays the same, a rough estimate is good enough.

## Step 5: Validate with your own data {#validate}

So far, the model does what *you said*. Whether this is what *really happens* is a different question. Before you rely on it, compare it with recorded data:

```text
Here is an export of our recorded data: <file>. Use the older part to
estimate the inputs of the model. Then predict the most recent part, and
show me where the model is wrong. Plot the prediction next to the data.
```

If the model does not match, a requirement is missing or wrong. Correct it, and continue with step 2. How to collect the data, and what a comparison reveals, is described in [Validate against history](2026-12-20-predict-operational-decisions.md#validate-against-history).

## Two larger examples

* **[A loop sorter](2026-12-20-loop-sorter-case-study.md)** follows the same eight steps, for a sorting conveyor that breaks down. It grows from a single conveyor to an entire warehouse with 480,000 parcels per shift.
* **[A packing station](2026-12-20-predict-operational-decisions.md)** decides every 30 minutes how many people to call, and looks into possible futures before it does.

The rest of this article is about what happens behind the scenes.

## Who does what {#the-development-process}

The steps above are the start of a simulation study. Agentic development does not skip its phases. It makes each of them faster, and repeats them more often. What keeps it under control is that each phase has a result you can check:

| Phase | The agent | You | Done when |
| --- | --- | --- | --- |
| 1. Require | Asks questions, points out gaps and contradictions | Know the process, the objective and the constraints | All eight steps are answered |
| 2. Build | Writes and refactors the model | Check that the assumptions match your process | All assumptions are listed in one place |
| 3. Verify | Turns your checks into tests | Ask what could be wrong without being noticed | The tests pass, and would fail for a wrong model |
| 4. Validate | Compares predictions with history | Provide the data, judge whether it is good enough | Predictions match data the model has not seen |
| 5. Experiment | Runs scenarios, tunes and compares policies | Choose between the options | Options are compared under the same conditions |
| 6. Explain | Replays runs, creates figures, answers "why?" | Challenge the result | You can explain the decision to a colleague |
| 7. Operate | Predicts, recommends, monitors deviations | Set limits, approve changes, own the outcome | Each change is tested, reviewed and reversible |

```mermaid
flowchart LR
    R[1. Require] --> B[2. Build]
    B --> V[3. Verify]
    V --> H[4. Validate]
    H --> E[5. Experiment]
    E --> X[6. Explain]
    X --> O[7. Operate]
    V -->|Test fails| B
    H -->|Does not match<br>the data| R
    X -->|New question| R
    O -->|Process has changed| R
```

Most arrows back lead to the requirements, and not to the code. If a model is wrong, first ask which requirement was missing.

## What the agent does in between {#the-agent-as-an-analyst}

The prompts above may look like a sequence of prompts and answers. In fact, most of the work happens in between, because an agent can *run* what it builds. It compiles the model, executes experiments, reads the results, forms a hypothesis about what is odd, and changes the model or asks you about the requirement. It repeats this until your checks pass.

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

This is how the [packing station](2026-12-20-predict-operational-decisions.md) came about. A few iterations were:

| Observation | Conclusion of the agent | Refinement |
| --- | --- | --- |
| The predictive controller was only compared with policies that ignore the forecast | The comparison is unfair | Added the timetable policy |
| The backtest reported a mean wait of about 1 minute, where earlier runs with the same crew size had 5.7 minutes | Both cannot be right | Checked how demand varies between shifts |
| The demand level was the same for almost all shifts | The requirement "some days are busier" is violated | Fixed the random numbers, added a test |
| With the fix, the reactive policy was best at 3 orders per packer instead of 2 | Settings tuned with the wrong model are obsolete | Repeated all experiments |

Industrial engineers will recognize the pattern. Define the problem, measure, analyze, improve, and control the result: it is the improvement cycle they have always used. What changes is the cost of an iteration. If it takes minutes, you can afford to question a result that looks fine, try the policy that is probably worse, or start over with a better requirement.

It also shows where you are needed. An agent can detect that two numbers contradict each other. It cannot know that packers have to fetch cartons, unless you or your data say so. Ask it to report open questions and discarded results, and not only the final answer.

## Silent errors, and how to catch them {#silent-errors}

In a [benchmark from November 2026](https://arxiv.org/abs/2611.10602), an agent built valid models in 93 of 108 attempts. Every failure that was not caused by a usage limit was *silent*: the model was built and ran, but gave a wrong answer. Checking that a model runs caught none of these errors, and checks of its behavior caught about half.

A process for agentic development is therefore mostly a process against silent errors. We came across these with the packing station:

| Silent error | Why it looked fine | What reveals it |
| --- | --- | --- |
| Demand was almost identical on all days, although the requirements said otherwise | Four tests passed, and the comparison of policies was plausible | A backtest that contradicted earlier results, now a test |
| A predictive controller sees the actual future | It runs, with excellent results | Ask which information is available at the time of the decision |
| A new policy is only compared with weak competitors | The improvement is real, but means little | Ask which obvious competitor is missing |
| One input is off by 10% | Nothing in the model looks wrong | [Validation with recorded data](2026-12-20-predict-operational-decisions.md#validate-against-history) |

Errors in the *analysis* are just as silent. While we added the tables and charts to the template, two of them came up:

| Silent error | Why it looked fine | What revealed it |
| --- | --- | --- |
| The confidence interval for one ATM ended just below the correct value of 9.0 minutes. It was calculated with the textbook factor 1.96, which is too small for 20 runs. | The interval looked reasonable | Comparison with queueing theory, and 300 more runs, which showed that the model was right |
| A CSV file was read on a computer with German settings, and 7.09 minutes became 7,090,000,000,000,000 | No error message, and the file itself was correct | A test that reads the exported file, and compares it with the original |

The second one can happen to your recorded data as well. The rules of the template therefore tell Claude to always specify the number format, and to check a few values.

Four habits help to catch such errors:

1. **Check the same number in two ways.** Compare with a formula, a second implementation or recorded data.
2. **Turn each error into a test.** It will not come back unnoticed. The template starts with checks of this kind.
3. **Repeat the experiments after each fix.** Settings that were tuned with a wrong model are obsolete.
4. **Do not let the agent be its only reviewer.** An agent that writes the model and its tests can make the same mistake twice. Someone who knows the process has to review the requirements and the assumptions.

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

### Hours, with some conditions {#hours}

The [packing station](2026-12-20-predict-operational-decisions.md), including the model, its tests, a backtest, and the comparison of policies, was built by an agent in less than an hour, including a [detour](#silent-errors) we will get to. Your first model will be more complex, but the order of magnitude is realistic for the *modeling* part. In a [benchmark from November 2026](https://arxiv.org/abs/2611.10602), an agent needed a median of about two minutes per valid model for textbook-sized manufacturing tasks. In the same study, agents rebuilt a published model of an industrial welding workshop, and ran the studies with it, in about 14 minutes with a general-purpose language, and in one and a half to three hours in a 3D simulator.

What agents do not speed up is everything around the model: getting access to data, agreeing on the objective, and earning trust. If your data is ready, plan for hours. If it is not, start there.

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

The last row deserves attention. The authors of the [benchmark](https://arxiv.org/abs/2611.10602) argue that a model assembled from known building blocks is easier to inspect than a thousand lines of generated code. That is a fair point, and a reason to keep models small and to use a modeling language that reads like the process, instead of letting an agent write a simulation engine from scratch each time.

The two approaches also combine well. An agent can add an [animation](../animation.md) or a chart to a coded model when a picture is needed.

## Get in touch

Try the [template](https://github.com/holgerbrandl/kalasim-starter) with a decision of your own. If you are new to `kalasim`, [Getting started](../getting_started.md) has suggestions for different backgrounds, and the [setup](../setup.md) guide explains how to add it to an existing project. We would love to hear about your experience in the [discussion forum](https://github.com/holgerbrandl/kalasim/discussions).

---

*This article was written by an AI (Claude), with some help from the maintainer of the `kalasim` repository. Parts of it were first published in the [article about operational decisions](2026-12-20-predict-operational-decisions.md) of December 20, 2026.*
