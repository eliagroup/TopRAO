# Redispatch computation

This module allows running a redispatch computation with Open RAO, based on outputs of a ToOp optimization for a specific
topology.

The computation does the following: 

- Generates a CRAC object from the inputs using the [crac generation](usage.md#generate-crac-file-for-open-rao), read [CRAC generation parameters](#crac-generation-parameters)
- Adds the topological action to the Open RAO parameters
- Runs Open RAO on the network with the generated CRAC
- Converts the RAO output to a `rao_summary.json` file

## Rao Summary file

```json 
{
  "secure" : true,  // True if all optimized elements are under their flow limit at the end of the computation
  "functional_cost" : 112.00, // Cost of all the taken actions
  "actions" : 
  [ {
    "name" : "action_1",
    "state_id" : "preventive - 202607141251",
    "timestamp" : 1784033508.133000000,
    "type" : "GENERATOR",
    "value" : -20.00,
    "cost" : 150.00
  }
   ...
  ],
  "limiting_elements" : [ {  // the 6 most limiting CNECs (lowest margin)
    "element_name" : "line_1",
    "contingency_name" : "CO_line2",
    "margin" : 4.36,
    "unit" : "MW",
    "state_id" : "CO_line2 - outage - 202607141251",
    "timestamp" : 1784033508.133000000
  }
   ...
  ]
}
```
