# CRAC generation parameters

Parameters used by TopRAO to filter the monitored elements and create remedial actions from the elements present 
in the grid.

## Parameters

### affectedCnecMinActivePowerDiff
A branch is monitored in the RAO for a specific contingency if:

$$
|P_{basecase} - P_{contingency}| > affectedCnecMinActivePowerDiff
$$

Default value is `5` (in MW).

### affectedCnecMinLoadingDiff
A branch is monitored in the RAO for a specific contingency if:

$$
|Loading_{basecase} - Loading_{contingency}| > affectedCnecMinLoadingDiff
$$

Where $Loading_{state}$ is the ratio of the current (or active power) on the branch over the current (or active power) limit on the branch.

Default value is `0.1`

### pstActionsFromNetwork
Whether PST actions generation from network should be enabled.

Default value is `true`.

### pstTapChangeMaxUp
Maximum taps change allowed for the optimizer in direction "up".

Default value is `3`.

### pstTapChangeMaxDown

Maximum taps change allowed for the optimizer in direction "down".

Default value is `3`.

### redispatchActionsFromNetwork
Whether redispatch actions generation from network should be enabled.

Default value is `true`.

### redispatchGeneratorRequiredMaxP
Minimal value of generator's maxP required to be considered in redispatch actions (in MW).

Default value is `17.5`

### redispatchActivationCost
Activation cost of a generator.

Default value is `100`

### redispatchCostUp
Cost of 1 MW change up on a generator.

Default value is `1`

### redispatchCostDown
Cost of 1 MW change down on a generator.

Default value is `1`

### redispatchActionsCountries
Countries for which generators actions are created from network.

Default value is all countries.

### pstActionsCountries
Countries for which PST actions are created from network.

Default value is all countries.

### limitMultiplierPreventive
Multiplier applied on branches' limits for preventive state.

Default value is `1`

### limitMultiplierOutage
Multiplier applied on branches' limits for outage state.

Default value is `1`

### redispatchActions
List of forced redispatch actions to create. Will be generated independently of the ones generated from network.  
If a forced action applies to a generator that already has an action generated from network, the "from network" action will be removed.
 
Fields :
 - id
 - generator_distribution_keys : dictionary with generator ids and distribution keys
 - activation_cost
 - variation_cost_up
 - variation_cost_down
 - active_power_max
 - active_power_min

## JSON representation
Example :
```json
{
  "redispatch_cost_up": 2,
  "redispatch_cost_down": 2,
  "redispatch_actions_countries": ["DE", "FR"],
  "pst_actions_countries": ["DE", "FR"],
  "redispatch_actions" : [
      {
        "id" : "action_1",
        "generator_distribution_keys" : {"gen1" : 0.8, "gen2" : 0.2},
        "activation_cost" : 100,
        "variation_cost_up" : 1.2,
        "variation_cost_down" : 1.5,
        "active_power_max" : 200,
        "active_power_min" : 100
      }
    ]
}
```
