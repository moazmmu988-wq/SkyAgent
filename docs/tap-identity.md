# What a tap is aimed at

The model answers with an element number. That number means nothing one screen read
later: the list is numbered from 1 on every read, and the screen can move between the
decision and the press. So the tap path does not press a number, and it does not press
a coordinate. It presses an element it can find again.

## The rule

An element is identified by its app, its class, its resource id, and the words it says.
The words include what is inside it, because a list row keeps its text in a child view.

A target with no words and no resource id is not an identity. It is only ever found at
its exact bounds, and never by class alone. A row that has moved is found by its words.
A row that says nothing is not guessed at.

Pressed only after a fresh read confirms the element is still there. Refused when it is
gone, and refused when its bounds are empty or off the screen, because the middle of
nothing is (0,0), a corner of the screen.

## Why it is written down

The first version of this guard identified a Settings row as "a LinearLayout in
com.android.settings". Every one of those words was true and none of them identified
anything. On the probe that walks away from the screen and then presses, it matched the
first LinearLayout it found and pressed a different row. It passed its unit tests, it
compiled, and it would have shipped.

The probe found it in one run because the probe tests the refusal, not the happy path.

## What proves it

- `ElementWordsTest` holds the shape that broke the labels: a row whose words live in a
  child view, a row with its own words, a row with none.
- `TargetBoundsTest` holds the empty and off-screen refusals, and goes red when the guard
  is removed.
- A model-free probe on a probe branch presses a real row, walks away and must refuse, and
  hands the guard a target with no size and must refuse. It runs in minutes because no model
  is loaded. The probe itself is scaffolding and does not ship; what it proved is here.
