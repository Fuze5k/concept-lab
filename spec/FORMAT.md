# conceptlab/2: a machine in one JSON object

You describe a cut-away model of a real mechanism, the kind that stands in a science museum: brass, steel and copper on a wooden stand,
sawn open where it matters, driven by the visitor's own hand. A program builds the shapes, works out every motion and checks the mechanics.

**Space.** Millimetres. +x is right, +y is up, +z comes towards the player. The origin is the middle of the top of the stand (the stand is
drawn for you). Everything stays within x -260..260, y 0..460, z -120..120. Good models are 280 to 420 tall or 340 to 480 wide.

**The drive.** One number, u, moves everything. The player takes one part by hand:
`"drive": {"kind": "turn", "part": ID, "seconds": S}`: u counts turns and never ends; S seconds for one turn when it runs by itself.
`"drive": {"kind": "slide", "part": ID, "axis": "x|y|z", "distance": MM, "seconds": S}`: u goes from 0 to 1 while the part travels MM along the
axis (negative = the other way); the part itself needs a `keys` motion that does exactly this.

**Top level:** `format` ("conceptlab/2"), `id` (lowercase, - allowed), `title` (max 40 characters), `question` (max 60), `summary` (max 200),
`drive`, `parts` (4-40), `flows` (0-8, optional), `sounds` (0-48, optional), `steps` (3-6).

## Parts
`{"id", "name" (max 40), "info" (max 200, shown when the player touches it), "shape", "finish", ...}` and, when needed:
`color` "#RRGGBB" · `at` [x,y,z] · `turn` [degrees around x, then y, then z] · `on` ID (stands on that part and moves with it; `at` then counts from
that part's origin) · `move` · `copies` · `only` [step numbers in which it exists] · `inside` ID of a shell it must never leave (this is checked).

**finish:** brass, steel, copper, gold, iron, aluminium, bronze, blued, wood, rubber, porcelain need no color. enamel, cloth, glass, light need one.
Let metals carry the model and keep one or two enamel colours for what matters most. Take clear, middle-bright colours: deep ones turn black in the room.

**shape:** (every shape sits around its own origin; wheels, discs and plates face the player)
- `{"type":"turned","profile":[[radius,height],...]}` made on a lathe around y: the silhouette from the bottom to the top. For handles, columns, pistons, valves, knobs.
- `{"type":"shell","section":[[radius,height],...],"open":180}` hollow, around y: the closed outline of the wall's cross-section, sawn open by so many degrees towards the player. For cylinders, housings, barrels.
- `{"type":"plate","outline":[[x,y],...],"thick":T,"holes":[{"at":[x,y],"r":R}],"smooth":false}` cut from sheet, centred on z. `smooth` rounds the corners. For frames, levers, arms, cams, sliders, teeth. Draw a real outline, not a rectangle.
- `{"type":"disc","r":R,"thick":T,"hole":H}` around z. For axles (long and thin), pulleys, washers.
- `{"type":"gear","teeth":N,"r":R,"thick":T,"hole":H}` R is the pitch radius, where the teeth meet.
- `{"type":"sprocket","teeth":N,"r":R,"thick":T,"hole":H}` R is where the chain lies.
- `{"type":"chain","around":[IDs of sprockets]}` a roller chain drawn tight around them; the first one drives it. `{"type":"belt","around":[IDs of discs],"width":W}` likewise. Both take no at, on, move or copies.
- `{"type":"tube","path":[[x,y,z],...],"r":R,"smooth":true,"closed":false}` a round bar or pipe. For pipes, wires, rings, frames of bent rod.
- `{"type":"spring","r":R,"wire":W,"turns":N,"length":L}` stands on y 0.
- `{"type":"block","size":[w,h,d],"round":R}` and `{"type":"ball","r":R}`. Use blocks rarely: they look like toys.

**copies:** `{"count":N,"step":[x,y,z],"late":D}` in a row, or `{"count":N,"ring":"z"}` in a ring around the part's own origin (draw the part away from it).
With `late`, copy n sees u - n*D: one motion becomes a wave through a row. Parts `on` a copied part are copied with it.

## Motion
Leave `move` out for anything that stands still or only rides `on` another part.
- `{"type":"turns","degrees":360,"axis":"z"}` driven by u directly, degrees for each 1 of u, clockwise for the player. The part the player turns has this.
- `{"type":"meshed","with":GEAR}` a gear driven by a gear. The ratio comes from the teeth. The distance of the centres must be the sum of the two r, and r / teeth must be equal. Their axles must be parallel, in any direction. Gears that touch must run together: use this, not two motions of their own.
- `{"type":"chained","by":[CHAIN,...]}` a sprocket (or the hub it stands on) driven by a chain or belt; with several chains, by the one that exists in the present step. All sprockets of a chain need the same r / teeth and the same z.
- `{"type":"rod","foot":{"part":ID,"at":[x,y,z]},"head":{"part":ID,"at":[x,y,z]}}` a connecting rod, drawn upright from its own origin, held by two points. It cannot stretch; only a spring can.
- `{"type":"pushed","by":{"part":ID,"at":[x,y,z]},"length":L,"axis":"y"}` a slider (piston) that moves along its axis only, always L away from the pin. Use the rod's length for L.
- `{"type":"keys","keys":[{"u":0,"move":[x,y,z],"turn":[x,y,z]},...],"every":P}` anything else: offsets from the rest place at chosen u, joined smoothly. 2 to 24 keys. With `every` they repeat: first key at u 0, last at u P, both the same.
- `{"type":"swings","degrees":D,"every":P,"axis":"z","shift":0}` to and fro, P of u for a full swing.

## Flows and steps
Flow: `{"id","color","path":[[x,y,z],...],"beads":10,"seconds":3}`: shining beads that run along a path (water, heat, current, force).
They move only while the machine moves. What flows only at times, because a valve or a port opens and shuts, needs `"open":[[from,to],...]`, the stretches of u in which it is open (and `"every":P`, 1 if left out): one flow
for each way, e.g. steam into the left end with `"open":[[0,0.5]]` and into the right end with `"open":[[0.5,1]]`. The stretches must agree with the valves you draw.
Step: `{"title" (max 40), "text" (max 200), "look":[IDs that shine], "glass":[IDs that turn to glass], "flows":[IDs], "play":[from,to]}`. `play` is required with a sliding drive
(the stretch of u this step runs through) and forbidden with a turning one.

## Sounds
`{"part":ID,"u":U,"play":"C5","every":P}`: the part is heard, and shines for a moment, whenever u passes U, and again every P of u (needed with a turning drive that repeats).
`play` is a note from "C4" to "C6" ("F#4", "Bb5"), or "click", "knock", "thud". Give a machine the few sounds it really makes, at the moment it makes them: the
part must be moving there. Whoever turns the crank then plays them himself, fast or slow, forwards or backwards.

## What is checked
Gears that do not mesh or that touch without running together, chains that do not fit their wheels, rods that would stretch, parts that leave their shell or the space, sounds of parts that do not move, and **parts that hang in the
air**: every part must touch another one that at last stands on y 0. Give each wheel an axle and each axle a frame that reaches the stand.
