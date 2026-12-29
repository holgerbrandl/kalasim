# What Can You Predict in a Wafer Fab?

*Where simulation helps chip makers to decide, where it fails, and how to tell the difference. October 5, 2026*

A model of a modern chip factory can have more than 1,000 machines, and products that take over 500 steps. Lots return to the same machines again and again, and any of these machines can fail in the next hour. Can you predict anything in such a place?

Yes, quite a lot, if you ask the right question. We read what manufacturers, software vendors and researchers have published about simulating real wafer fabs, and looked for one thing: numbers that were compared with reality.

![Forecast accuracy in real wafer fabs: about 98% for the monthly cycle time of a fab, above 90% for work arriving at work centers, about 95% for the output of high-volume and 70% for very low-volume products, 50% for the week and 10% for the day in which a single lot is completed. Below, which forecast fits decisions for months, days and hours](2026-10-05-simulation-in-semiconductor-manufacturing_files/what_can_be_predicted.png)

!!! abstract "In short"

    * **Totals are predictable, single lots are not.** A good model gets the cycle time of a fab right within a few percent, but the completion day of a lot only one time in ten.
    * **Ask what a gain is compared to.** An improvement of 10% over a naive rule can shrink to 1% over a good one.
    * **Averages hide the problem.** Two groups of machines with the same uptime can differ in cycle time by a factor of four.

## Three decisions, three kinds of forecast {#decisions}

### Months ahead: how much can we produce? {#capacity}

The traditional answer is a spreadsheet that compares the load of each machine group with its capacity. It cannot tell how long lots will wait, and waiting is most of the problem in a busy fab.

[GlobalFoundries](https://www.informs-sim.org/wsc22papers/349.pdf) in Singapore added a simulation on top of the data it already had for the spreadsheet. The predicted monthly cycle time was off by 2.1% on average, compared to 6.9% for the curve used before. Interestingly, this did not need much live data. For decisions about months, a simple model with decent inputs can be enough.

It does not make the spreadsheet obsolete. [Infineon](https://www.informs-sim.org/wsc19papers/221.pdf) uses static planning to select sensible scenarios, and simulation to examine them.

### Days ahead: when do we stop a machine? {#maintenance}

Maintenance has to be done, but the day can often be chosen. The best one is a day on which little work arrives, and this is something a model can predict.

At [Infineon in Dresden](https://www.informs-sim.org/wsc12papers/includes/files/inv276.pdf), maintenance planners were given a simple traffic light, calculated by a simulation: green means that few lots are expected. In [Kulim](https://www.informs-sim.org/wsc17papers/includes/files/307.pdf), Infineon simulates the next seven days for all work centers every night, with a reported accuracy above 90%. Its main benefit may be a social one. Production, maintenance, engineering and planning want different things, and the forecast gives them the same picture to discuss.

### Hours ahead: which lot goes next? {#dispatching}

This is the hardest one, because details matter and expire quickly. In a [panel of eight simulation experts](https://www.informs-sim.org/wsc25papers/inv161.pdf), Adar Kalir of Intel estimates that a prediction for the state of the line is significantly off after 8 to 12 hours. His advice is to look ahead only 2 to 4 hours, and to start again every 15 to 30 minutes.

What this can achieve is shown by a study on [waiting time limits](https://www.informs-sim.org/wsc24papers/con249.pdf). After some steps, a wafer must be processed further within a given time, or it may have to be scrapped. Before a lot is released, the model simulates several possible futures and estimates the risk. Tested with several months of past data from a real fab, it recognized 21 of 31 violations.

The price was 681 false alarms, so that only 3% of the warnings were right. Is that bad? The authors argue that it is not: holding a lot back for a short time costs almost nothing, while a scrapped one is expensive. Whether a forecast is good enough depends on the cost of being wrong, and not on its accuracy.

## Why single lots are so hard {#lots}

[Infineon and D-SIMLAB](https://www.informs-sim.org/wsc20papers/190.pdf) tried to predict when each lot would be finished, up to eight weeks ahead. Half of the lots were completed in the predicted week, and one in ten on the predicted day. For 82% of them, the prediction was off by at most seven days. And this was the easy version, in which the model already knew when new lots would be started. With the plan available at the time, all values were slightly lower.

This is not a flaw of the model that more effort would fix. Lots are put on hold for all sorts of reasons. A model can get the *number* of these events right, but it cannot know *which* lots they will affect.

People are the other reason. [Nexperia](https://www.informs-sim.org/wsc22papers/351.pdf) modeled its photolithography area, and matched the real average throughput within 0.2%. But the model changed reticles, the masks for the exposure, only about half as often as the real fab. The simulated operators always followed the rule, and the real ones did not. So a model can be right in total, and still wrong about how the work is done.

## Two ways to fool yourself {#pitfalls}

### Comparing with a weak baseline {#baseline}

[Flexciton and Seagate](https://www.informs-sim.org/wsc22papers/335.pdf) published one of the rare reports on a scheduler that went live for large parts of a fab. During the trials, they estimated the improvement in weighted cycle time over twelve hours:

| Compared with | Improvement |
| --- | ---: |
| First in, first out | 9.8% |
| Last in, first out | 8.7% |
| Dispatching rules tuned for this fab | 1.2% |

It is the same scheduler in all three rows. The authors explain that short snapshots miss effects that build up over time, and they saw another benefit: specialists had to intervene by hand far less often. Still, the last row is the one to ask for.

The same happens to artificial intelligence. On a public benchmark, a [learned dispatcher](https://arxiv.org/abs/2302.07162) beat the best simple rule by 17% and 8% in two scenarios, measured by a score that combines delays and cycle time. When [Infineon and partners](https://arxiv.org/abs/2505.11135) compared benchmarks with data from industry, double-digit improvements in tardiness shrank to at most 4%, and at most 1% was left for throughput. In a factory this expensive, 1% can be worth a lot. But it is not 17%.

### Trusting the average {#averages}

Suppose two groups of five machines are both available 85% of the time. Are they equally good? [Applied Materials](https://www.informs-sim.org/wsc24papers/con250.pdf) simulated this. Only the pattern of failures differs, from short and frequent to long and rare:

| Failures | Time between failures | Repair time | 5 machines | 20 machines |
| --- | ---: | ---: | ---: | ---: |
| Short and frequent | 45.5 hours | 8 hours | 6.6 | 2.5 |
| Medium | 3.9 days | 16 hours | 10.3 | 2.7 |
| Long and rare | 15 days | 2.6 days | 27.2 | 6.1 |

The two columns on the right show the cycle time as a multiple of the pure processing time. With the same average uptime, lots take four times as long if the failures are long and rare. A larger group of machines absorbs much of this. A spreadsheet with average uptimes shows none of it, which is a good reason to simulate.

## What AI changes, and what it does not {#ai}

Simulation and AI are often presented as competitors. In a fab, they need each other:

* **Simulation is where AI can practice.** No manufacturer lets an algorithm learn by trial and error in production. A system from [KAIST and its spin-off DAIM Research](https://www.informs-sim.org/wsc22papers/337.pdf) uses reinforcement learning to direct more than 1,000 transport vehicles below the ceiling of a fab. It is in commercial use, and tested with a virtual factory before it is connected to real vehicles.
* **AI can help to build models.** A [language model trained for the task](https://mssanz.org.au/modsim2025/files/M02.chotaliya.pdf) turned descriptions of supply chains into working simulations, and did so better than general-purpose ones. But AI also [invents machines and connections](https://arxiv.org/abs/2603.25898) that nobody described, in particular if the structure of a system is complex. Somebody has to check.
* **AI does not remove uncertainty.** A machine that breaks down tomorrow is a surprise for a neural network as well.

And in the long run? The [expert panel](https://www.informs-sim.org/wsc25papers/inv161.pdf) was asked to look as far as 2050. Its members expect models of entire fabs that are always up to date, connected models along the supply chain, and tools that do not require a specialist. They see different roles for people: some expect automated decisions to become superior, others expect humans and AI to work side by side. We would add one wish: more results from live operation. Most of the gains we found were measured in simulation, or with data from the past.

## A checklist for your own project {#checklist}

None of this is specific to chips. It applies wherever many jobs compete for unreliable machines.

1. **Start with the decision.** It determines the horizon, the level of detail, and how often to repeat the forecast.
2. **Predict totals if you can.** If you need single jobs, use ranges, and look only a short time ahead.
3. **Ask what a wrong forecast costs**, in both directions.
4. **Compare with the best simple rule**, and not with the worst one.
5. **Model failures as they happen**, with their duration and frequency, and not as an average.
6. **Check more than one metric against history.** If throughput fits but the number of setups does not, something is missing. [Backtesting](2026-12-20-predict-operational-decisions.md#validate-against-history) shows how to do this.

## Trying it with `kalasim` {#kalasim}

`kalasim` is a general-purpose library, and not a ready-made fab simulator. There are no built-in models of cluster tools or ceiling transport. It does provide the building blocks for the questions above: machines with [failures and repairs](../examples/machine_shop.md), queues with [priorities](../resource.md), and [metrics](../monitors.md) for waiting and utilization.

For decisions within hours, the experimental [`explore()`](../exploration.md) tries several options from the current state of a running model, and continues with the best one. [This example](2026-12-20-predict-operational-decisions.md#the-example-a-packing-station) does it every 30 minutes for a packing station, and also compares the result with simple rules. To build a model of your own process with an AI agent, see [Agentic Simulation Development](2026-12-29-agentic-simulation-development.md).

## Conclusion {#conclusion}

So, what can you predict in a wafer fab? How much it will produce, how long this will take on average, and where work will pile up in the coming days. Not when a particular lot will be finished, and not which machine will fail tomorrow.

That is less than the term *digital twin* promises, but it is enough for many decisions. The successful projects in this article did not try to predict everything. They picked one decision, chose a forecast that was just good enough for it, and repeated it as often as needed. For a capacity plan, this meant a simple model with few live data. For waiting time limits, it meant accepting many false alarms.

Better algorithms and AI will move the limits, but they will not remove them. The most useful question is therefore not *how accurate is the model?*, but *does it lead to better decisions than the best simple rule we have?* If you can answer that with your own data, you are ahead of much of what has been published.

What was the hardest thing to predict in your factory? Tell us in the [discussion forum](https://github.com/holgerbrandl/kalasim/discussions).

## About the sources {#sources}

This is a selection of published studies, and not a systematic review. Please keep in mind:

* **Success is published more often than failure.** Several reports were written together with the vendor of the software. D-SIMLAB is a co-author of all studies on GlobalFoundries and Infineon in the sections on months, days and single lots, and Flexciton of the one on Seagate.
* **Accuracy is not defined in the same way everywhere.** The figure at the top combines different fabs, horizons and metrics. The values for products are based on earlier experience of the authors.
* **The panel paper contains expert opinions**, and no measurements.

| Topic | Source |
| --- | --- |
| Capacity | Ab Rahim et al. (2022), [Application of a Simulation Model to Forecast Cycle Time Based on Static Model Input](https://www.informs-sim.org/wsc22papers/349.pdf) |
| Capacity | Seidel et al. (2019), [An Integration of Static and Dynamic Capacity Planning for a Ramping Fab](https://www.informs-sim.org/wsc19papers/221.pdf) |
| Maintenance | Scholl et al. (2012), [A Multi-Stage Discrete Event Simulation Approach for Scheduling of Maintenance Activities](https://www.informs-sim.org/wsc12papers/includes/files/inv276.pdf) |
| Maintenance | Seidel et al. (2017), [Harmonizing Operations Management of Key Stakeholders in Wafer Fab](https://www.informs-sim.org/wsc17papers/includes/files/307.pdf) |
| Waiting time limits | May, Kiefer and Lanza (2024), [Digital Twin Based Uncertainty Informed Time Constraint Control](https://www.informs-sim.org/wsc24papers/con249.pdf) |
| Single lots | Seidel et al. (2020), [Challenges Associated with Realization of Lot Level Fab Out Forecast](https://www.informs-sim.org/wsc20papers/190.pdf) |
| Photolithography | Deenen, Adriaensen and Fowler (2022), [Building a Digital Twin of the Photolithography Area of a Real-World Wafer Fab](https://www.informs-sim.org/wsc22papers/351.pdf) |
| Scheduling | Konstantelos et al. (2022), [Fab-Wide Scheduling of Semiconductor Plants](https://www.informs-sim.org/wsc22papers/335.pdf) |
| Machine failures | Keith, Anvar and Arturo (2024), [Relationship Between Equipment Uptime Variability Metrics and Cycle Time](https://www.informs-sim.org/wsc24papers/con250.pdf) |
| Transport | Hong et al. (2022), [Semiconductor Fab OHT Management System and Digital Twin](https://www.informs-sim.org/wsc22papers/337.pdf) |
| Learned dispatching | Tassel et al. (2023), [Semiconductor Fab Scheduling with Self-Supervised and Reinforcement Learning](https://arxiv.org/abs/2302.07162) |
| Learned dispatching, size of a fab model | Stöckermann et al. (2025), [Scalability of Reinforcement Learning Methods for Dispatching](https://arxiv.org/abs/2505.11135) |
| AI-built models | Chotaliya et al. (2025), [A Foundational Framework for Generative Simulation Models](https://mssanz.org.au/modsim2025/files/M02.chotaliya.pdf) |
| AI-built models | Lekshmi P and Karanjkar (2026), [Integrating Resilience and Human Oversight into LLM-Assisted Modeling](https://arxiv.org/abs/2603.25898) |
| Past and future | Fowler et al. (2025), [Simulation in Semiconductor Manufacturing Between 2000 and 2050](https://www.informs-sim.org/wsc25papers/inv161.pdf) |

