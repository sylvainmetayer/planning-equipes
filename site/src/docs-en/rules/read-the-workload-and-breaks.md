---
twin: regles/lire-la-charge-et-les-pauses
---
# Read the workload and the breaks

> **In short**
>
> - In *Diagnostic*, the *Workload* tab gives one line per staff member; the *Meals and breaks* tab gives the day stand by stand.
> - Both read the saved schedule, recompute nothing, and export as CSV.
> - To do first: have a solved or imported plan.

You read what each person works (hours, evenings, weekends) and where the breaks and meals fall, to relieve someone, pay the hours and prepare the catering.

## Read everyone's workload: the Workload tab

The *Workload* tab says what each staff member received over the whole event: one line per person, every column sortable. It is where you choose whom to relieve, and where the hours for payroll are read.

1. Open *Diagnostic*, *Workload* tab.
2. Sort by hours or by fairness to spot the gaps.
3. If need be, refine with the "Always-empty columns" and "Only those with no rest day" boxes (see below).
4. Export as CSV: "Hours for the payroll" or "Fairness".

The columns:

| Column | What it says |
| --- | --- |
| Hours | The person's hours, and their gap to the median (the middle value: as many people below as above) |
| Hours per week | Flagged past 35 h, a minor's ceiling, and 48 h, the legal ceiling for everyone |
| Evening | From the time set in *Settings*, *Solve* tab, the only evening in the application |
| Weekend, public holidays, Sunday | The work done on those days |
| Night | For payroll, after 22:00 |
| Maximum opening span | The longest day, from the start of the first shift to the end of the last, breaks included; and the number of days beyond 12 hours (flagged at 12 hours, or at the ceiling of the "Opening span of a day" rule when it is switched on) |
| Demanding seats, variety of stands, wishes satisfied | The quality of what they were given |
| Days worked, rest days, longest streak | The rhythm of presence |

Good to know:

- columns where everyone is at zero stay hidden until you tick "Always-empty columns"; "Only those with no rest day" keeps just the people who have none;
- the hours, in the table as in the payroll export, are read either on the **published plan** (what the staff received, proposed by default as soon as one exists) or on the **saved plan**; the file says which one and from when, the other counters remaining those of the saved plan.

## Read breaks and meals: the Meals and breaks tab

The *Meals and breaks* tab says where the legal breaks and the meals of a given day fall. It reads the saved schedule without recomputing anything.

1. Open *Diagnostic*, *Meals and breaks* tab.
2. Choose the day at the top of the tab (it is kept in the address).
3. Go through the three parts below.
4. For a break nobody can relay, click "Open the seat": the seat panel helps you look for who could come.

- **The breaks**, stand by stand: who steps out, at what time at the latest, and who relays. A break nobody can relay is a breach of a mandatory rule. Below, the meal break owed to anyone working on both sides of a meal window.
- **The catering**: how many people are on their meal break, hour by hour and location by location, to know what to prepare and where to bring it. Minors are counted in brackets, never named; "The whole event as CSV" exports every day.
- **The tight walks**: the trips between two consecutive seats that leave little time, with the walking time and what is missing.
