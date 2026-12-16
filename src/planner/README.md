# Destination planner experiments

Only local unit tests and instrumentation tests compile [these types](kotlin/dev/freedive/PlannerTrials.kt). Both app builds keep their existing offline behavior. Use synthetic requests, for example the [bilingual fixtures](../../benchmarks/README.md). Never pass real screen, voice or user data.

Implement `DestinationPlanner.suggest` to return one `Destination` or `null` for abstention. Check `isCancelled()` before and during expensive work. Keep backend failures visible to the test runner.

For raw accuracy measurements, call the backend directly on every fixture row, including refusals. Compare with `OfflinePlanner.suggest(row.request) { false }`. Record wrong answers, abstentions and failed runs separately.

For a cancellation or agreement test, use one `PlannerTrials` instance per session.

```kotlin
val trials = PlannerTrials()
val trial = requireNotNull(trials.start("Take me to the camera"))
trial.run(planner)
val suggestion = trials.take(trial)
```

Run inference on a worker. Start and consume trials on the owner thread. Call `trials.cancel()` on Stop, edits, lost focus or a changed screen. A new request supersedes the previous one, even with identical text. A result can be consumed once. Reading early discards pending work.

Exact launches skip the model. Other recognized commands and unsupported inputs yield no destination. For a supported paraphrase, `run()` uses the offline suggestion and `run(planner)` additionally requires the selected planner to agree. This guard filters model errors, so use direct calls for accuracy measurements. No result grants approval or dispatches an Android action.
