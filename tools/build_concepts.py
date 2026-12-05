#!/usr/bin/env python3
"""Generate the six shipped ConceptScene files into ../concepts/. Run, then run validate.py.

The JSON files are the product; this script only saves arithmetic (pin heights, edge angles, pipe segments).
"""
import json
import math
import os

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "concepts")


def r(v):
    if isinstance(v, (list, tuple)):
        return [r(x) for x in v]
    return round(float(v), 4)


def part(pid, name, shape, pos, size, color, info, rot=None, opacity=None, anim=None):
    d = {"id": pid, "name": name, "shape": shape, "pos": r(pos), "size": r(size), "color": color}
    if rot is not None:
        d["rot"] = r(rot)
    if opacity is not None:
        d["opacity"] = opacity
    if anim is not None:
        d["anim"] = anim
    d["info"] = info
    return d


def flow(fid, label, color, points, speed=0.25, dots=5):
    return {"id": fid, "label": label, "color": color, "points": r(points), "speed": speed, "dots": dots}


def step(title, text, highlight=None, flows=None, moves=None):
    d = {"title": title, "text": text}
    if highlight:
        d["highlight"] = highlight
    if flows:
        d["flows"] = flows
    if moves:
        d["moves"] = [{"part": p, "pos": r(pos)} for p, pos in moves]
    return d


def pipe(prefix, name, color, pts, thick, info):
    """Thin axis-aligned boxes following a polyline made of x- or y-aligned segments."""
    out = []
    for i, (a, b) in enumerate(zip(pts, pts[1:])):
        c = [(a[k] + b[k]) / 2 for k in range(3)]
        size = [abs(b[k] - a[k]) + thick if abs(b[k] - a[k]) > 1e-9 else thick for k in range(3)]
        out.append(part(f"{prefix}{i + 1}", name, "box", c, size, color, info))
    return out


def scene(sid, title, summary, parts, flows, steps):
    return {"schema": "conceptlab/1", "id": sid, "title": title, "summary": summary, "parts": parts, "flows": flows, "steps": steps}


def write(doc):
    path = os.path.join(OUT, doc["id"] + ".json")
    with open(path, "w") as f:
        json.dump(doc, f, indent=1)
        f.write("\n")
    print("wrote", os.path.normpath(path), len(doc["parts"]), "parts")


# ---------------------------------------------------------------- 1. heat pump
def heat_pump():
    hot = [(-0.08, 0.85, 0), (-0.38, 0.85, 0), (-0.38, 0.15, 0), (-0.06, 0.15, 0)]
    cold = [(0.06, 0.15, 0), (0.3, 0.15, 0), (0.3, 0.85, 0), (0.08, 0.85, 0)]
    parts = [
        part("ground", "Ground", "box", [0, 0.01, 0], [1.1, 0.02, 0.6], "#6b7280", "The ground slab the outdoor unit and the house stand on."),
        part("room", "Indoor air", "box", [-0.38, 0.5, 0], [0.26, 0.9, 0.5], "#ffd9a0", "The air inside the house. The heat pump moves heat into it, so it warms up.", opacity=0.2),
        part("condenser", "Condenser coil (indoor)", "box", [-0.38, 0.5, 0], [0.12, 0.7, 0.3], "#e4572e",
             "Hot, high-pressure refrigerant gas turns back into a liquid here and gives its heat to the indoor air.", opacity=0.6),
        part("evaporator", "Evaporator coil (outdoor)", "box", [0.3, 0.5, 0], [0.12, 0.7, 0.3], "#3b82f6",
             "Cold liquid refrigerant boils here at a temperature below the outside air, so it absorbs heat even on a cold day.", opacity=0.6),
        part("fan", "Outdoor fan", "cylinder", [0.47, 0.5, 0], [0.22, 0.04, 0.22], "#9ca3af",
             "The fan pushes outside air across the evaporator so more heat can be picked up.", rot=[0, 0, 90], anim={"type": "spin", "axis": "y", "speed": 1.2}),
        part("compressor", "Compressor", "cylinder", [0, 0.85, 0], [0.16, 0.2, 0.16], "#f97316",
             "An electric pump that squeezes the refrigerant gas. Higher pressure means a higher temperature.", anim={"type": "pulse", "axis": "y", "speed": 0.8}),
        part("valve", "Expansion valve", "cone", [0, 0.15, 0], [0.1, 0.12, 0.1], "#22c55e",
             "A narrow opening that drops the pressure of the liquid. The refrigerant gets very cold and is ready to absorb heat again.", rot=[0, 0, -90]),
    ]
    parts += pipe("hotpipe", "Hot refrigerant line", "#ef4444", hot, 0.02, "Pipe carrying hot, compressed refrigerant from the compressor to the indoor coil and on to the valve.")
    parts += pipe("coldpipe", "Cold refrigerant line", "#60a5fa", cold, 0.02, "Pipe carrying cold, low-pressure refrigerant from the valve through the outdoor coil and back to the compressor.")
    flows = [
        flow("hot_side", "Hot, high-pressure refrigerant", "#ef4444", hot, 0.2, 6),
        flow("cold_side", "Cold, low-pressure refrigerant", "#38bdf8", cold, 0.2, 6),
    ]
    steps = [
        step("Heat hides in cold air", "Even winter air holds heat. A fan pulls it across the outdoor coil, where cold liquid refrigerant boils and soaks the heat up.", ["evaporator", "fan"], ["cold_side"]),
        step("The compressor adds pressure", "The compressor squeezes the gas. Squeezed gas gets hot, hotter than the air inside the house. This is where the electricity goes.", ["compressor"], ["hot_side"]),
        step("The indoor coil releases heat", "The hot gas flows through the indoor coil and condenses to a liquid. The heat it gives up warms the room.", ["condenser", "room", "hotpipe1", "hotpipe2", "hotpipe3"], ["hot_side"]),
        step("The valve drops the pressure", "The liquid squeezes through the expansion valve. Its pressure falls, so it turns very cold and can absorb heat from outside again.", ["valve"], ["hot_side", "cold_side"]),
        step("One loop, heat moved", "The same refrigerant circles forever. A heat pump moves heat instead of making it: typically 3 to 4 units of heat for 1 unit of electricity.", None, ["hot_side", "cold_side"]),
    ]
    return scene("heat-pump", "How a heat pump warms a house", "A loop of refrigerant carries heat from cold outside air into the house, using far less electricity than direct heating.", parts, flows, steps)


# ---------------------------------------------------------------- 2. pin tumbler lock
def lock():
    xs = [-0.1, -0.05, 0.0, 0.05, 0.1]
    key_h = [0.10, 0.16, 0.08, 0.14, 0.12]
    base = 0.28
    shear = 0.5
    deltas = [shear - (base + h) for h in key_h]
    key_rest = -0.32
    parts = [
        part("housing", "Lock housing", "box", [0, 0.43, 0], [0.7, 0.58, 0.22], "#9ca3af", "The fixed outer body of the lock. It holds the driver pins and springs that press down on the pin stacks.", opacity=0.3),
        part("plug", "Plug", "cylinder", [0, 0.32, 0], [0.36, 0.6, 0.36], "#d4a017", "The cylinder that turns when you turn the key. It can only turn if nothing crosses the line between plug and housing.", rot=[0, 0, 90], opacity=0.45),
        part("shear", "Shear line", "box", [0, shear, 0], [0.6, 0.006, 0.2], "#ef4444", "The gap between the plug and the housing. The plug turns only when every pin stack splits exactly at this line.", opacity=0.8),
        part("blade", "Key blade", "box", [key_rest, 0.26, 0], [0.32, 0.04, 0.08], "#cbd5e1", "The flat part of the key. Its cuts, the bitting, decide how high each pin stack is lifted."),
        part("bow", "Key bow", "cylinder", [key_rest - 0.21, 0.26, 0], [0.09, 0.03, 0.09], "#cbd5e1", "The head of the key that you hold.", rot=[90, 0, 0]),
    ]
    for i, (x, d) in enumerate(zip(xs, deltas)):
        parts.append(part(f"bit{i + 1}", f"Key cut {i + 1}", "box", [key_rest + x, base + d / 2 - 0.02 + 0.02, 0], [0.03, d, 0.05], "#94a3b8",
                          "A raised step on the key. Its height is exactly what lifts this pin stack to the shear line."))
    for i, (x, h) in enumerate(zip(xs, key_h)):
        parts.append(part(f"keypin{i + 1}", f"Key pin {i + 1}", "cylinder", [x, base + h / 2, 0], [0.035, h, 0.035], "#f59e0b",
                          "The lower pin of a stack. Each one has a different length, so only the right key lifts them all to the right height."))
    for i, (x, h) in enumerate(zip(xs, key_h)):
        parts.append(part(f"driver{i + 1}", f"Driver pin {i + 1}", "cylinder", [x, base + h + 0.06, 0], [0.035, 0.12, 0.035], "#3b82f6",
                          "The upper pin, pushed down by a spring. Without the right key it sticks across the shear line and blocks the plug."))
    key_in = [("blade", [0.0, 0.26, 0]), ("bow", [-0.21, 0.26, 0])]
    for i, x in enumerate(xs):
        key_in.append((f"bit{i + 1}", [x, base + deltas[i] / 2, 0]))
    lift = []
    for i, (x, h, d) in enumerate(zip(xs, key_h, deltas)):
        lift.append((f"keypin{i + 1}", [x, base + d + h / 2, 0]))
        lift.append((f"driver{i + 1}", [x, shear + 0.06, 0]))
    # bits: fix centre so that bit top = base + delta (blade top is base)
    parts_fixed = []
    for p in parts:
        if p["id"].startswith("bit"):
            i = int(p["id"][3:]) - 1
            p = dict(p)
            p["pos"] = r([key_rest + xs[i], base + deltas[i] / 2, 0])
        parts_fixed.append(p)
    drivers = [f"driver{i}" for i in range(1, 6)]
    keypins = [f"keypin{i}" for i in range(1, 6)]
    steps = [
        step("Locked: pins block the plug", "Springs push every driver pin down across the shear line, so the plug cannot turn. A wrong key cannot lift them all to the right height.", drivers + ["shear"]),
        step("The key slides in", "The key enters the plug. Its cuts, from deep to shallow, line up under the five key pins.", ["blade", "bow"] + [f"bit{i}" for i in range(1, 6)], None, key_in),
        step("The cuts lift each pin stack", "Each cut raises its stack by a different amount. Short key pins need tall cuts, tall key pins need shallow cuts.", keypins + drivers, None, lift),
        step("Every split lands on the shear line", "Now each gap between key pin and driver pin sits exactly on the shear line. Nothing crosses it, so the plug is free to turn and the bolt moves.", ["shear"] + keypins + drivers),
    ]
    return scene("pin-tumbler-lock", "How a pin tumbler lock knows the right key", "Five spring-loaded pin stacks block a lock until the correct key lifts every stack to exactly the same line.", parts_fixed, [], steps)


# ---------------------------------------------------------------- 3. four stroke engine
def engine():
    top, bot = 0.78, 0.42
    parts = [
        part("block", "Engine block", "box", [0, 0.6, 0], [0.36, 0.6, 0.22], "#9ca3af", "The cast body with the cylinder bore the piston slides in.", opacity=0.3),
        part("head", "Cylinder head", "box", [0, 0.95, 0], [0.36, 0.1, 0.22], "#6b7280", "The cap on top of the cylinder. It holds the valves, the spark plug and the intake and exhaust ports."),
        part("intake_port", "Intake port", "box", [-0.24, 0.95, 0], [0.24, 0.06, 0.08], "#38bdf8", "The passage that brings fresh air and fuel to the cylinder."),
        part("exhaust_port", "Exhaust port", "box", [0.24, 0.95, 0], [0.24, 0.06, 0.08], "#9ca3af", "The passage that carries burnt gas out of the cylinder."),
        part("valve_in", "Intake valve", "cylinder", [-0.07, 0.95, 0], [0.03, 0.14, 0.03], "#22c55e", "Opens to let fresh air and fuel in, then closes. Open means pushed down."),
        part("valve_ex", "Exhaust valve", "cylinder", [0.07, 0.95, 0], [0.03, 0.14, 0.03], "#ef4444", "Opens to let burnt gas out, then closes."),
        part("spark", "Spark plug", "cylinder", [0, 1.0, 0], [0.04, 0.12, 0.04], "#fde047", "Makes the spark that ignites the compressed fuel and air mixture.", anim=None),
        part("piston", "Piston", "cylinder", [0, bot, 0], [0.24, 0.12, 0.2], "#cbd5e1", "Moves up and down in the cylinder. Rising squeezes the gas, falling is pushed by the burning gas."),
        part("rod", "Connecting rod", "box", [0, bot - 0.21, 0], [0.03, 0.3, 0.03], "#94a3b8", "Links the piston to the crankshaft. Shown straight here to keep the picture simple."),
        part("crank", "Crankshaft", "cylinder", [0, 0.1, 0], [0.22, 0.06, 0.22], "#64748b", "Turns the piston's up and down motion into rotation. It turns two full times for each four-stroke cycle.", rot=[90, 0, 0]),
    ]
    parts[6].pop("anim", None)
    vin_open, vin_closed = [-0.07, 0.91, 0], [-0.07, 0.95, 0]
    vex_open, vex_closed = [0.07, 0.91, 0], [0.07, 0.95, 0]
    flows = [
        flow("fresh", "Fresh air and fuel", "#38bdf8", [(-0.58, 0.95, 0), (-0.07, 0.95, 0), (-0.07, 0.8, 0), (-0.04, 0.5, 0)], 0.3, 6),
        flow("burnt", "Burnt gas", "#9ca3af", [(0.04, 0.5, 0), (0.07, 0.8, 0), (0.07, 0.95, 0), (0.58, 0.95, 0)], 0.3, 6),
    ]
    def piston_at(y):
        return [("piston", [0, y, 0]), ("rod", [0, y - 0.21, 0])]
    steps = [
        step("1. Intake", "The piston moves down and the intake valve opens. The falling piston sucks a mix of air and fuel into the cylinder.", ["piston", "valve_in", "intake_port"], ["fresh"], piston_at(bot) + [("valve_in", vin_open)]),
        step("2. Compression", "Both valves are shut and the piston rises. It squeezes the mixture into a much smaller space, which makes it hot and ready to burn.", ["piston"], None, piston_at(top) + [("valve_in", vin_closed)]),
        step("3. Power", "The spark plug fires and the mixture burns. The expanding gas shoves the piston down hard. This is the only stroke that makes power.", ["spark", "piston"], None, piston_at(bot)),
        step("4. Exhaust", "The exhaust valve opens and the rising piston pushes the burnt gas out. Then the exhaust valve closes and the cycle starts again.", ["piston", "valve_ex", "exhaust_port"], ["burnt"], piston_at(top) + [("valve_ex", vex_open)]),
        step("Two turns, one power stroke", "Four piston strokes take two full turns of the crankshaft, but only one of them delivers power. Multi-cylinder engines stagger these strokes to run smoothly.", ["crank"]),
    ]
    return scene("four-stroke-engine", "How a four-stroke engine turns fuel into motion", "One cylinder and four piston strokes: intake, compression, power and exhaust.", parts, flows, steps)


# ---------------------------------------------------------------- 4. greenhouse effect
def greenhouse():
    mol_pos = [(-0.35, 0.45, 0.0), (-0.1, 0.55, 0.1), (0.1, 0.42, -0.1), (0.3, 0.55, 0.05), (0.45, 0.45, -0.05), (0.0, 0.62, -0.12)]
    parts = [
        part("sun", "Sun", "sphere", [-0.45, 0.9, 0], [0.18, 0.18, 0.18], "#fde047", "Sends out light, mostly visible light. Not to scale: the real Sun is far bigger and farther away.", anim={"type": "pulse", "axis": "y", "speed": 0.3}),
        part("surface", "Earth's surface", "box", [0, 0.03, 0], [1.1, 0.06, 0.5], "#2f855a", "Land and ocean. They absorb sunlight, warm up, and then give heat back out as infrared radiation."),
        part("atmosphere", "Atmosphere with greenhouse gases", "box", [0, 0.52, 0], [1.1, 0.3, 0.5], "#60a5fa", "A thin layer of air. Most of it lets sunlight through, but gases such as water vapour, carbon dioxide and methane absorb infrared heat.", opacity=0.25),
    ]
    for i, p in enumerate(mol_pos):
        parts.append(part(f"gas{i + 1}", "Greenhouse gas molecule", "sphere", p, [0.06, 0.06, 0.06], "#e5e7eb",
                          "A molecule such as CO2 or CH4. It absorbs infrared and re-emits it in all directions, so about half goes back down.", anim={"type": "bob", "axis": "y", "speed": 0.4}))
    flows = [
        flow("sunlight", "Sunlight in", "#fde047", [(-0.4, 0.85, 0), (-0.2, 0.5, 0), (-0.05, 0.07, 0)], 0.3, 6),
        flow("ir_up", "Infrared from the surface", "#fb923c", [(0.12, 0.07, 0), (0.12, 0.4, 0)], 0.3, 4),
        flow("ir_back", "Infrared sent back down", "#ef4444", [(0.0, 0.55, 0.0), (0.15, 0.3, 0), (0.2, 0.07, 0)], 0.25, 4),
        flow("ir_out", "Infrared escaping to space", "#f472b6", [(0.42, 0.07, 0), (0.42, 1.05, 0)], 0.3, 4),
    ]
    steps = [
        step("Sunlight arrives", "Sunlight passes through the atmosphere. About 30% bounces straight back to space from clouds, ice and bright surfaces; the rest warms the land and ocean.", ["sun", "atmosphere"], ["sunlight"]),
        step("The surface glows in infrared", "A warm surface sends heat back up as infrared radiation, which our eyes cannot see.", ["surface"], ["ir_up", "sunlight"]),
        step("Gases catch the heat", "Greenhouse gas molecules absorb the infrared and re-emit it in every direction. Part of it goes back down and warms the surface again.", [f"gas{i}" for i in range(1, 7)], ["ir_up", "ir_back"]),
        step("Some heat still escapes", "Part of the infrared passes through gaps and leaves for space. The balance between heat in and heat out sets the temperature.", ["atmosphere"], ["ir_out", "ir_back"]),
        step("More gas, more warming", "Without greenhouse gases Earth's average surface would be about -18 C instead of about +15 C. Adding more CO2 and methane traps more heat.", [f"gas{i}" for i in range(1, 7)], ["ir_back", "ir_out"]),
    ]
    return scene("greenhouse-effect", "How the greenhouse effect keeps Earth warm", "Sunlight warms the surface; greenhouse gases slow how fast that heat escapes to space.", parts, flows, steps)


# ---------------------------------------------------------------- 5. hydro dam
def dam():
    water = [(-0.3, 0.6, 0), (-0.05, 0.6, 0), (-0.05, 0.12, 0), (0.14, 0.12, 0), (0.4, 0.1, 0)]
    elec = [(0.14, 0.36, 0), (0.14, 0.58, 0), (0.58, 0.58, 0)]
    parts = [
        part("reservoir", "Reservoir", "box", [-0.35, 0.3, 0], [0.5, 0.55, 0.5], "#3b82f6", "Water stored high behind the dam. Because it is high up it holds a lot of potential energy.", opacity=0.5),
        part("dam", "Dam wall", "box", [-0.05, 0.35, 0], [0.14, 0.7, 0.5], "#9ca3af", "A thick wall that holds the water back and creates the height difference, called the head.", opacity=0.6),
        part("penstock_v", "Penstock (falling)", "cylinder", [-0.05, 0.36, 0], [0.05, 0.48, 0.05], "#1d4ed8", "A big pipe that guides water down from the reservoir. The deeper it falls, the faster and more forceful the water gets."),
        part("penstock_h", "Penstock (to turbine)", "cylinder", [0.045, 0.12, 0], [0.05, 0.19, 0.05], "#1d4ed8", "The last stretch of pipe that aims the fast water at the turbine.", rot=[0, 0, 90]),
        part("turbine", "Turbine", "cylinder", [0.14, 0.12, 0], [0.13, 0.04, 0.13], "#f97316", "A wheel with curved blades. The pushing water spins it, turning the water's energy into rotation.", anim={"type": "spin", "axis": "y", "speed": 1.0}),
        part("shaft", "Shaft", "cylinder", [0.14, 0.2, 0], [0.025, 0.14, 0.025], "#64748b", "Connects the turbine to the generator above it.", anim={"type": "spin", "axis": "y", "speed": 1.0}),
        part("generator", "Generator", "cylinder", [0.14, 0.3, 0], [0.12, 0.14, 0.12], "#facc15", "Magnets spin past coils of wire and push electric current through them. Modern turbines turn up to about 90% of the water's energy into electricity.", anim={"type": "spin", "axis": "y", "speed": 1.0}),
        part("tailwater", "River below the dam", "box", [0.4, 0.07, 0], [0.4, 0.1, 0.5], "#60a5fa", "After the turbine the water flows on down the river. It is not used up.", opacity=0.5),
        part("pylon", "Power pylon", "box", [0.5, 0.3, 0], [0.04, 0.6, 0.04], "#475569", "Carries the electricity away over high-voltage lines."),
        part("crossbar", "Power line", "box", [0.4, 0.58, 0], [0.36, 0.03, 0.03], "#475569", "A transformer raises the voltage first: high voltage wastes much less energy over long distances."),
    ]
    flows = [flow("water", "Falling water", "#38bdf8", water, 0.25, 8), flow("power", "Electricity", "#fde047", elec, 0.3, 5)]
    steps = [
        step("Water waits up high", "The dam holds water far above the river. High water stores energy, like a ball held high.", ["reservoir", "dam"], None),
        step("Gravity speeds it up", "Water enters the penstock and falls. Stored height energy becomes the energy of fast-moving water.", ["penstock_v", "penstock_h"], ["water"]),
        step("The turbine spins", "The fast water hits the turbine blades and spins the wheel. The water leaves into the river below.", ["turbine", "tailwater"], ["water"]),
        step("The generator makes electricity", "The shaft spins the generator. Spinning magnets near wire coils make an electric current.", ["shaft", "generator"], ["power"]),
        step("Power goes to the grid", "A transformer raises the voltage and power lines carry the electricity to towns. Hydropower supplies roughly 15% of the world's electricity.", ["pylon", "crossbar"], ["power", "water"]),
    ]
    return scene("hydro-dam", "How a dam turns falling water into electricity", "Height, gravity, a turbine and a generator turn a river into electric power.", parts, flows, steps)


# ---------------------------------------------------------------- 6. neural network
def network():
    ins = [(-0.4, y, 0) for y in (0.3, 0.5, 0.7)]
    hid = [(0.0, y, 0) for y in (0.2, 0.4, 0.6, 0.8)]
    outs = [(0.4, y, 0) for y in (0.35, 0.65)]
    parts = []
    for i, p in enumerate(ins):
        parts.append(part(f"in{i + 1}", f"Input {i + 1}", "sphere", p, [0.09] * 3, "#38bdf8", "An input neuron. It holds one number from the data, for example the brightness of one pixel."))
    for i, p in enumerate(hid):
        parts.append(part(f"hid{i + 1}", f"Hidden neuron {i + 1}", "sphere", p, [0.09] * 3, "#a78bfa", "A hidden neuron. It adds up its weighted inputs and passes on a result. Together, hidden neurons learn useful patterns."))
    for i, p in enumerate(outs):
        parts.append(part(f"out{i + 1}", f"Output {i + 1}", "sphere", p, [0.09] * 3, "#34d399", "An output neuron. Its number is the network's answer, for example how likely it is that the picture shows a cat."))
    edge_info = "A weight: a number that says how strongly one neuron influences the next. Learning means adjusting these numbers."
    n = 0
    for layer_a, layer_b in ((ins, hid), (hid, outs)):
        for a in layer_a:
            for b in layer_b:
                n += 1
                dx, dy = b[0] - a[0], b[1] - a[1]
                length = math.hypot(dx, dy)
                ang = math.degrees(math.atan2(dy, dx))
                parts.append(part(f"w{n}", "Weight", "box", [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, 0], [length, 0.006, 0.006], "#94a3b8", edge_info, rot=[0, 0, ang], opacity=0.5))
    parts.append(part("rail", "Loss meter", "box", [0.55, 0.55, 0], [0.02, 0.7, 0.02], "#64748b", "A scale for the loss: how wrong the answer is. High on the rail means very wrong, low means almost right."))
    parts.append(part("loss", "Loss marker", "sphere", [0.55, 0.88, 0], [0.07] * 3, "#ef4444", "Shows the current loss. Training pushes this marker down."))
    flows = [
        flow("forward_a", "Signal moving forward", "#38bdf8", [ins[0], hid[1], outs[0]], 0.3, 4),
        flow("forward_b", "Signal moving forward", "#38bdf8", [ins[2], hid[2], outs[1]], 0.3, 4),
        flow("forward_c", "Signal moving forward", "#38bdf8", [ins[1], hid[3], outs[1]], 0.3, 4),
        flow("backward", "Error moving backward", "#ef4444", [outs[0], hid[1], ins[0]], 0.3, 4),
        flow("backward_b", "Error moving backward", "#ef4444", [outs[1], hid[2], ins[2]], 0.3, 4),
    ]
    inputs = [f"in{i}" for i in range(1, 4)]
    outputs = ["out1", "out2"]
    hidden = [f"hid{i}" for i in range(1, 5)]
    steps = [
        step("Numbers go in", "A network starts with numbers: pixels of a photo, words turned into numbers, or sensor readings. Each input neuron holds one.", inputs),
        step("The signal moves forward", "Each neuron multiplies its inputs by weights, adds them up and passes the result on. Layer by layer the numbers flow to the output.", hidden + outputs, ["forward_a", "forward_b", "forward_c"]),
        step("The answer is compared", "The output is compared with the correct answer. The gap is the loss. At the start the weights are random, so the loss is high.", outputs + ["rail", "loss"]),
        step("The error moves backward", "Backpropagation works out how much each weight contributed to the error and nudges every weight a little in the direction that reduces it.", hidden + inputs, ["backward", "backward_b"]),
        step("Repeat until it learns", "After thousands of examples the loss drops. The same network, with better weights, now gives good answers on data it has never seen.", ["rail", "loss"], ["forward_a", "forward_b"], [("loss", [0.55, 0.28, 0])]),
    ]
    return scene("neural-network", "How a neural network learns", "Numbers flow forward to an answer, the error flows backward, and the weights are nudged until the answer improves.", parts, flows, steps)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for build in (heat_pump, lock, engine, greenhouse, dam, network):
        write(build())
