# Idle-cut for emptied rocks

## The idea

A bot sometimes stands at a job doing nothing: the rocks are mined out and slow to come back, or
it is "fighting" with nothing to attack. After 20 minutes the watchdog rescues it. That is a
long time to stand still. `-Dbots.jobs.emptyStart` cuts the job short when the bot is at a rock
job, or in a fight with no target, and has made no progress.

Hunting, fishing, trees and the burn step of firemaking are exempt on purpose. Waiting is normal
there.

## What we found

It was built and its unit tests pass. It never got a side-by-side test, because the problem it
solves is too rare to measure.

We counted the watchdog's "idle at the job for 20 minutes" lines in 660 old three-hour logs:

* Normal worlds: 1 to 7 per run, typically 3.
* Worlds started with bots sent to walled or crowded monster spots: up to 26. But two thirds of
  those were fights that still had a target, stuck on something else. The feature leaves those
  alone by design.
* Idles the feature could actually cut: never more than about 10 in a run, under any start-up
  setting we had.

With three events in one world and three in the other, no test can show "half as many". The run
would be valid and still say nothing.

## Why it is not done

The premise could not be tested. This is the plainest case of a lesson we learned several times:
count how often the problem happens in an existing log *before* building the fix.

## What to try next

* Count it on your own world first. A world that has run for weeks, with more bots at higher
  Mining levels, may empty rocks far more often than a three-hour test does. If you see dozens a
  day, the feature is worth testing there.
* The watchdog's idle line does not say what kind of idle it was. Add a short tag (rock, no
  target, has target) so the events the feature can cut are countable. That makes a fair test
  possible.
* One untried way to force the case: `-Dsmartbots.seed.job=<a rock job>` sends every bot to the
  same job, which should empty the rocks. It is an artificial world, so say so in your report
  and do not judge anything else from that run.
* The stuck fights that still hold a target are the larger group. They are a different bug and
  worth their own look.

## How you would know it works

In a setup with at least 20 cuttable idles in the OFF world, ON has half or fewer. The number
of jobs started does not fall. Bots do not bounce off a job and straight back into it. Exempt
jobs show no cuts at all.
