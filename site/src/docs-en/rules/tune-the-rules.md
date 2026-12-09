---
twin: regles/regles-du-planning
---
# Tune the schedule rules

> **In short**
>
> - You adjust the thresholds and the level of each rule, and you spot a rule blocked by missing data.
> - On which screen: *Planning rules* (*Rules* menu entry), *Rule list* tab; the thresholds are written in *Settings*.
> - To have done before: have run a solve, to read the breaches of the last analysis.

You adjust what decides the plan: the thresholds, the level of each organisation rule, and you know when a rule is blocked by missing data.

![The Planning rules page](/images/fr/regles.webp "Planning rules")

Everything is set in *Planning rules* (*Rules* menu entry), *Rule list* tab, in three blocks. Nothing is written before "Save", and "Run the solve again" is one click away. These rules come from labour law: [what the Labour Code requires of a schedule](/code-du-travail/) says what the software applies by itself and what it leaves to your judgement.

## Legal obligations

One row per rule the law imposes, read only: its plain name and the article that grounds it, the thresholds it reads, the breaches of the last analysis, and a "Set in Settings" link to *Settings › Legal*, the only place where thresholds are written. A click on the name opens its full text and the history of its settings.

## Organisation policy

The rules your organisation gives itself: workload balance, continuity on a stand, the meal break, the supervision of minors by an adult. Each has a **level**, which you choose for the edition:

- **Mandatory**: a plan that breaks it cannot be delivered, as with a legal rule. It is counted, not weighed: the screen then offers no weight;
- **High**, **Normal** or **Light**: a preference that the solve weighs accordingly. The exact weight (1 to 500) is in the rule's panel; "Normal" is the shipped level.

Making mandatory a rule the edition cannot keep yields an impossible plan: the hard-failure diagnosis names it. Disabling a protected rule (the meal break, the supervision of minors) asks for a confirmation, which recalls that you remain the employer and responsible for the schedule that goes out; the screen always shows what is disabled, and nothing is disabled for you. The two location rules are listed under one shared title, *Spread over the day* (far location changes, locations visited in a day), each keeping its own line, level and switch: it is a grouping on screen, no rule is merged.

## Advanced

The rest, folded by default ("Advanced settings"): assignment, adjustments, locks, comfort preferences. A rule there is dosed in three positions (low, normal, high) and can be switched off. A link to a rule of this block opens it by itself.

## The thresholds, in Settings

![Settings, Legal tab](/images/fr/docs/parametres-legal.webp "Settings › Legal: the ceilings and the meal windows")

The settings the rules read are in three tabs of *Settings*, behind "Advanced settings": *Legal*, *Organisation* and *Solve*. *Legal* and *Organisation* list, on a single form, every threshold the rules read (weekly ceilings, break, meal break, consecutive days, travel, late services); each line of *Planning rules* points there, and nothing is written before "Save". *Solve* shows the solve duration and the stop for lack of progress, set for the whole instance ([Solve the schedule](calculer-planning.md#régler-la-durée-du-calcul)), and carries the end-of-solve e-mail, the start of the evening (the only evening in the application) and the all-rounder game category.

## When a rule cannot improve: the floor

A rule that penalises nearly everything it evaluates is in fact measuring data missing from the reference data: no wish declared, no referent. Its points are a **floor** that no solve will move. The page flags it, names the data and leads to where it is entered.

## Find who changed a weight

Each change of a rule's weight or activation is kept with its before and after values, its date and its origin (screen, assistant, scenario, duplication), with nothing nominative, for as long as the edition. A rule's panel sets it next to the solves that followed.

## Breaks, consecutive days and travel

Four rules have their thresholds in *Settings › Organisation*.

- **The break: a gap or a relay.** A legal break that is due is taken in two ways: a **gap** of at least the duration set in the grid, or a **relay**, a colleague of the same stand holding a seat for the whole break. With neither, the plan is refused, as for an overrun of hours; nothing to declare, open the seat and the solve uses it. Since the break is rest, it is **deducted everywhere** (daily and weekly ceilings, hours and fairness, Staffing need, indicators): one number of hours on every screen.
- **Consecutive days.** The rule limits consecutive days worked: **eight by default, the number is adjustable**. The solve penalises the excess days without blocking, no text imposing a rolling count; an organisation that wants a blocking ceiling switches it on for its edition from the same page. A threshold beats a dosage: on a grid that asks for almost everyone every day, one day more or less decides whether a schedule with no breach exists, where no weight can.
- **The opening span of a day.** The rule caps the gap between a person's first start and last end on the same day, breaks included: **12 h by default, the ceiling is adjustable**. It is **off by default**; once switched on for the edition it is a strong preference (every minute beyond is counted) that you can make mandatory. The law bounds the opening span only indirectly, through the 11 h daily rest the solve already holds: the level and ceiling that suit you depend on your organisation's collective agreement, which is yours to check.
- **Travel time between two seats.** Two seats of the same person on two distant locations must leave time to walk from one to the other: the walking time is computed from the distance, a detour factor and a walking speed, **adjustable**, with a tolerance. Each minute missing from the buffer is penalised. The Rail and the timeline mark with a red chevron a sequence that is too tight ("20 min on foot, 10 min buffer") or a trip taken out of the break, and the Problems page lists them.

The name, the legal article and the reason of each rule are in the application's catalogue (Planning rules screen); what it costs and what was ruled out are in [The solver's rules](../comprendre/pourquoi-ces-regles.md).
