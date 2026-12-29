# Agentic Simulation Development: From Requirements to Evidence

*A step-by-step guide for people who know their process. December 29, 2026*

How many machines do we need? What happens if orders grow by 20%? Is a second shift worth it? A simulation model can answer such questions before you spend money. You try the options on a model, and not on your business.

Building such a model used to take a simulation specialist. With an AI agent, it takes someone who knows the process: **you**. This guide shows how to get from a question to a tested model, with a template to start from.

![The AI-centric modeling process: you provide the requirements, an AI agent builds and extends the model, the analytics and the process around it, and you review the evidence and refine the requirements](2026-12-29-agentic-simulation-development_files/ai_centric_process.png)

!!! abstract "In short"

    * **Describe your process in [eight steps](#describe-your-process).** The template asks the questions, and Claude can interview you.
    * **Claude builds the model.** It has to study the `kalasim` examples first, and turns your checks into tests.
    * **You judge the evidence.** A model that runs can still be wrong.

## Get the template {#getting-started}

The [kalasim starter](https://github.com/holgerbrandl/kalasim-starter) is a small project with everything you need: a form for your process, rules for the agent, and an example model with tests.

```bash
git clone https://github.com/holgerbrandl/kalasim-starter.git my-model
cd my-model
git remote remove origin

./gradlew test   # all tests should pass
./gradlew run    # simulates the example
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
class AtmQueue(config: AtmConfig = AtmConfig(), seed: Int = 42) : Environment(randomSeed = seed) {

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

## Step 4: Compare your options {#compare-options}

```text
Compare the options for our decision variables, and report the objective for
each of them. Use several seeds, and tell me how certain the result is.
Which obvious option is missing?
```

For the ATM, the answer is clear:

| ATMs | Mean wait |
| ---: | ---: |
| 1 | 8.8 min |
| 2 | **0.6 min** |
| 3 | 0.1 min |

Two ATMs are enough to stay below 5 minutes, and a third one is hardly noticed. Note that one ATM is only busy for 60% of the time, and customers still wait for almost 9 minutes. Results like this are why it is worth simulating instead of just dividing demand by capacity.

## Step 5: Validate with your own data {#validate}

So far, the model does what *you said*. Whether this is what *really happens* is a different question. Before you rely on it, compare it with recorded data:

```text
Here is an export of our recorded data: <file>. Use the older part to
estimate the inputs of the model. Then predict the most recent part, and
show me where the model is wrong.
```

If the model does not match, a requirement is missing or wrong. Correct it, and continue with step 2. How to collect the data, and what a comparison reveals, is described in [Validate against history](2026-12-20-predict-operational-decisions.md#validate-against-history).

## Two larger examples

* **[A parcel hub](2026-12-29-parcel-hub-case-study.md)** follows the same eight steps, for a sorting conveyor that breaks down. It grows from a single conveyor to an entire warehouse with 480,000 parcels per shift.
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

Four habits help to catch them:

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
