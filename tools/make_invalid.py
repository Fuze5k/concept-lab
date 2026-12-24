#!/usr/bin/env python3
"""Write tests/invalid/<code>__<case>.json: each is heat-pump.json with one defect. validate.py --expect-invalid and the Kotlin tests read them."""
import copy
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))
base = json.load(open(os.path.join(HERE, "..", "concepts", "heat-pump.json")))
out = os.path.join(HERE, "..", "tests", "invalid")
os.makedirs(out, exist_ok=True)


def case(name, mutate):
    d = copy.deepcopy(base)
    mutate(d)
    json.dump(d, open(os.path.join(out, name + ".json"), "w"), indent=1)


case("bad_schema__old_version", lambda d: d.update(schema="conceptlab/0"))
case("bad_id__uppercase", lambda d: d.update(id="Heat Pump"))
case("duplicate_id__two_parts", lambda d: d["parts"][1].update(id=d["parts"][0]["id"]))
case("unknown_key__invented_field", lambda d: d["parts"][0].update(material="steel"))
case("out_of_bounds__part_far_right", lambda d: d["parts"][2].update(pos=[0.9, 0.5, 0]))
case("out_of_bounds__flow_point_high", lambda d: d["flows"][0]["points"].__setitem__(0, [0, 3, 0]))
case("unknown_ref__highlight", lambda d: d["steps"][0].update(highlight=["flux_capacitor"]))
case("unknown_ref__flow", lambda d: d["steps"][0].update(flows=["nope"]))
case("unknown_ref__move_part", lambda d: d["steps"][1].update(moves=[{"part": "ghost", "pos": [0, 0.5, 0]}]))
case("bad_size__zero", lambda d: d["parts"][2].update(size=[0, 0.1, 0.1]))
case("bad_size__huge", lambda d: d["parts"][2].update(size=[2, 0.1, 0.1]))
case("bad_color__name", lambda d: d["parts"][2].update(color="red"))
case("bad_shape__torus", lambda d: d["parts"][2].update(shape="torus"))
case("bad_count__two_steps", lambda d: d.update(steps=d["steps"][:2]))
case("bad_count__no_parts", lambda d: d.update(parts=[]))
case("bad_text__empty_title", lambda d: d.update(title=""))
case("bad_text__long_info", lambda d: d["parts"][0].update(info="x" * 241))
case("bad_vector__two_numbers", lambda d: d["parts"][2].update(pos=[0, 0.5]))
case("bad_vector__nan_string", lambda d: d["parts"][2].update(pos=["a", 0.5, 0]))
case("bad_anim__speed", lambda d: d["parts"][4].update(anim={"type": "spin", "axis": "y", "speed": 9}))
case("bad_anim__type", lambda d: d["parts"][4].update(anim={"type": "explode", "speed": 1}))
case("bad_number__opacity", lambda d: d["parts"][1].update(opacity=0))
case("bad_number__flow_speed", lambda d: d["flows"][0].update(speed=5))
case("bad_type__root_list", lambda d: None)
json.dump([1, 2, 3], open(os.path.join(out, "bad_type__root_list.json"), "w"))
print("fixtures:", len(os.listdir(out)))
