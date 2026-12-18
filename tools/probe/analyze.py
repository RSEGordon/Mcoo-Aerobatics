"""Read the latest completed run of each FlightScenario fixture. No game access.

    python tools/probe/analyze.py
    python tools/probe/analyze.py --json --strict helicopter rotorcraft

The console summary and JSON use client ticks. The pose at t is an interpolated
observation; keys at t request the *next* sample. Neither the actual server tick
nor the private hover target is observable from the CSV.
"""
import argparse
import csv
import json
import math
from pathlib import Path
import re
import statistics
import sys


ROOT = Path(__file__).resolve().parents[2]
LANG = ROOT / "src/main/resources/assets/mcoo_like_jagger/lang"
LABELS = {}
for path in LANG.glob("*.json"):
    for key, value in json.loads(path.read_text(encoding="utf-8")).items():
        if ".state." in key:
            LABELS[value] = key.rsplit(".", 1)[-1]

ROTOR = {"helicopter", "rotorcraft", "helicopter_wind", "rotorcraft_wind", "helicopter_nostrafe"}
SIMPLE = {"quadcopter", "airship"}
PROFILES = ROTOR | SIMPLE | {"airplane", "baseline", "ui"}
NUMBERS = "x y z vx vy vz yaw pitch roll dx dy upX upY upZ forwardX forwardY forwardZ".split()


def load_csv(path, profile, end):
    with path.open(encoding="utf-8-sig", newline="") as file:
        rows = list(csv.DictReader(file))
    samples = []
    for tick, row in enumerate(rows):
        if int(row["tick"]) != tick or row["profile"] != profile or None in row.values():
            raise ValueError("inconsistent CSV row " + str(tick))
        if row["phase"] == "spawn":
            continue  # spawn intentionally repeats elapsed=-1
        if int(row["elapsed"]) != len(samples) - 12:
            raise ValueError("missing or out-of-order elapsed tick")
        for key in NUMBERS:
            if row[key]:
                row[key] = float(row[key])
                if not math.isfinite(row[key]):
                    raise ValueError("non-finite telemetry")
        for key in ("status", "assistStatus"):
            row[key] = LABELS.get(row[key], row[key])
        samples.append(row)
    if len(samples) != end + 59 + 12 or samples[-1]["phase"] != "stored":
        raise ValueError("incomplete recording")
    return samples[:12], samples[12:]


def wrap(deg):
    return (deg + 180) % 360 - 180


def distance(a, b):
    return math.sqrt(sum((a[k] - b[k]) ** 2 for k in "xyz"))


def delay(rows, key, expected):
    return next((i for i, row in enumerate(rows) if row[key] == expected), None)


def rotor(samples, checks, no_strafe, release_relaxes):
    # Time-to-status includes power checks, the controller's 20-tick dwell and client latency.
    first = delay(samples[126:386], "assistStatus", "HOVER")
    second = delay(samples[392:792], "assistStatus", "HOVER")
    lost_power = delay(samples[792:814], "assistStatus", "NO_POWER")
    degraded = delay(samples[392:792], "assistStatus", "LIMIT")
    reference = samples[392]
    tail = samples[692:792]
    max_error = max(distance(row, reference) for row in tail)
    max_vy = max(abs(row["vy"]) for row in tail)
    max_vxz = max(math.hypot(row["vx"], row["vz"]) for row in tail)
    excursion = max(distance(row, reference) for row in samples[392:792])
    yaw = wrap(samples[791]["yaw"] - samples[422]["yaw"])
    checks.update(first_hover=first is not None, climbed=samples[126]["y"] > samples[0]["y"] + 1,
                  manual_override=any(r["assistStatus"] == "STABILIZE" for r in samples[387:393]),
                  disturbance=excursion > .35,
                  fuel_pause=lost_power is not None and samples[813]["vy"] < 0)
    if release_relaxes:
        late_drift = abs(wrap(samples[791]["yaw"] - samples[692]["yaw"]))
        checks["yaw_relaxed_and_stopped"] = 12 < yaw < 75 and late_drift < 1
    else:
        checks["yaw_75deg"] = abs(yaw - 75) < 2
    if no_strafe:
        checks["degraded"] = degraded is not None and tail[-1]["assistStatus"] == "LIMIT"
    else:
        checks.update(recaptured=second is not None and all(r["assistStatus"] == "HOVER" for r in tail),
                      settled_velocity=max_vy < .012 and max_vxz < .018,
                      near_release_sample=max_error < .35)
    return dict(first_hover_ticks=first, second_hover_ticks=second,
                first_capture_delay_ticks=delay(samples[126:386], "assistStatus", "CAPTURE"),
                recapture_delay_ticks=delay(samples[392:792], "assistStatus", "CAPTURE"),
                peak_distance_from_t392=round(excursion, 6), tail_max_distance_from_t392=round(max_error, 6),
                tail_max_distance_from_final=round(max(distance(r, tail[-1]) for r in tail), 6),
                tail_max_abs_vy=max_vy, tail_max_speed_xz=round(max_vxz, 7),
                final_yaw=tail[-1]["yaw"], yaw_delta=round(yaw, 4), fuel_pause_ticks=lost_power,
                limit_after_recapture_ticks=degraded, final_assist=tail[-1]["assistStatus"])


def camera_errors(pose, frame, mirrored):
    """Compare the most recently rendered basis against the previous telemetry sample."""
    y, p, r = (math.radians(pose[key]) for key in ("yaw", "pitch", "roll"))
    sy, cy, sp, cp, sr, cr = math.sin(y), math.cos(y), math.sin(p), math.cos(p), math.sin(r), math.cos(r)
    forward = (-sy * cp, -sp, cy * cp)
    if mirrored:
        forward = tuple(-v for v in forward)
    up = (-cy * sr - sy * sp * cr, cp * cr, -sy * sr + cy * sp * cr)
    errors = []
    for prefix, expected in (("up", up), ("forward", forward)):
        actual = tuple(frame[prefix + axis] for axis in "XYZ")
        dot = sum(a * b for a, b in zip(actual, expected)) / math.hypot(*actual)
        errors.append(math.degrees(math.acos(max(-1., min(1., dot)))))
    return max(errors)


def airplane(s, checks):
    increments = [wrap(s[i]["roll"] - s[i - 1]["roll"]) for i in range(71, 261)]
    turn = sum(increments)
    hold = max(abs(wrap(r["roll"] - s[269]["roll"])) for r in s[260:270])
    level = max(abs(r[axis]) for axis in ["roll", "pitch"] for r in s[356:366])
    recovery = max(abs(s[419][axis]) for axis in ["roll", "pitch"])
    headings = [s[i]["yaw"] for i in (79, 129, 199, 219, 250)]
    shifts = [round(wrap(b - a), 4) for a, b in zip(headings, headings[1:])]
    errors = {}
    # Exclude camera-transition frames and Free Look. These are pose checks only;
    # they do not validate clipping, rendered pixels or third-party instruments.
    for view, start, stop in (("FIRST_PERSON", 78, 108), ("THIRD_PERSON_BACK", 118, 148),
                              ("THIRD_PERSON_FRONT", 158, 190)):
        values = [camera_errors(s[i-1], s[i], view.endswith("FRONT")) for i in range(start, stop)
                  if s[i]["camera"] == view]
        errors[view] = round(statistics.median(values), 3) if values else None
        checks["camera_" + view] = len(values) == stop - start and errors[view] < 10
    checks.update(complete_roll=turn >= 360 and min(increments) > -1,
                  manual_hold=hold < 1 and abs(s[269]["roll"]) > 135,
                  level=level < 1, nudge=min(r["roll"] for r in s[366:390]) < -3
                  and max(r["pitch"] for r in s[366:390]) > 3, recovery=recovery < 1,
                  mouse_reversal=shifts[0] > 10 and shifts[1] < -10 and shifts[3] > 5,
                  free_look=all(r["freeLook"] == "true" for r in s[200:211]) and abs(shifts[2]) < 1)
    return dict(roll_degrees=round(turn, 3), held_roll=s[269]["roll"], hold_drift_deg=round(hold, 4),
                level_max_abs_deg=level, final_recovery_abs_deg=recovery, yaw_deltas=shifts,
                median_camera_basis_error_deg=errors)


def assistant_roll(log, rows, checks):
    """Compare the actual FlightAssistant HUD reading with the expected screen bank.

    Delay diagnostics use one fixed offset per series, never the best match per sample.
    t is a client tick boundary, not necessarily the precise render timestamp.
    """
    pattern = r"\[LAB\] FA t=(\d+) view=(\w+) ready=(true|false) roll=(\S+) telemetry=(\S+)"
    observations = re.findall(pattern, log)
    result = {}
    for view in ("FIRST_PERSON", "THIRD_PERSON_BACK", "THIRD_PERSON_FRONT"):
        sign = -1 if view == "THIRD_PERSON_FRONT" else 1
        subset = [(int(t), ready, value, pose) for t, v, ready, value, pose in observations if v == view]
        ready_count = sum(ready == "true" for _, ready, _, _ in subset)
        stats = dict(samples=len(subset), ready=ready_count)
        result[view] = stats
        rolling, steady = [], []
        for t, ready, value, pose in subset:
            if ready != "true" or value == "null" or pose == "null":
                continue
            bank, telemetry = float(value), float(pose)
            if not math.isfinite(bank) or not math.isfinite(telemetry):
                continue
            if 260 <= t < 270 or 350 <= t < 366:
                steady.append(abs(wrap(bank - sign * telemetry)))
            # Ignore transition frames and intentional independent Free Look.
            if (78 <= t < 251 and not 110 <= t < 115 and not 150 <= t < 155
                    and not 192 <= t < 216):
                rolling.append((t, bank, telemetry))
        stats["rolling_samples"] = len(rolling)
        checks["FA_" + view] = False
        if rolling:
            # In front view the camera faces backwards. Log the non-mirrored
            # discrepancy too, so a sign reversal is diagnosable without guessing.
            medians = []
            for lag in range(4):
                errors = [abs(wrap(bank - sign * (rows[t-lag]["roll"] if lag else observed)))
                          for t, bank, observed in rolling]
                medians.append(round(statistics.median(errors), 4))
            stats.update(median_abs_error_deg_lags_0_to_3=medians,
                         same_tick_median_opposite_sign_deg=round(statistics.median(
                             abs(wrap(bank + sign * observed)) for _, bank, observed in rolling), 4))
            checks["FA_" + view] = (len(rolling) >= 4 and ready_count == len(subset)
                                    and medians[0] <= 12 and min(medians) <= 6)
        if view == "FIRST_PERSON":
            stats["steady_max_error_deg"] = round(max(steady), 4) if steady else None
            checks["FA_steady"] = bool(steady) and max(steady) <= 2
    return result


def analyze(directory):
    log = (directory / "client.log").read_text(encoding="utf-8", errors="replace")
    done = re.search(r"\[LAB\] complete (\w+)", log)
    if not done or "[LAB] FAILED" in log or "Minecraft has crashed!" in log:
        raise ValueError("not completed")
    profile = done[1]
    mods = dict(re.findall(r"^\s*-\s+(flymetothemcoo|mcoo_like_jagger|hiore|flightassistant|"
                           r"minecraft|fabricloader|fabric-api)\s+(\S+)", log, flags=re.M))
    checks = dict(hidden="GLFW_VISIBLE=0" in log, world="[LAB] world loaded" in log)
    result = dict(run=directory.name, mods=mods, checks=checks)
    if profile == "baseline":
        checks["native_pilot"] = "[LAB] no add-on, native pilot=true" in log and "mcoo_like_jagger" not in mods
    elif profile == "ui":
        checks.update(garage="[LAB] garage request=true" in log and "VehicleGarageScreen@" in log,
                      registry=log.count("Entry[id=mcoo_like_jagger:settings,") == 1,
                      switch="[LAB] settings open=true" in log and "[LAB] settings 65 " in log,
                      keyboard="[LAB] settings 106 " in log,
                      fields=any(f"[LAB] PASS {count} OreKeybind fields" in log for count in ("eight", "ten")))
    else:
        end = 48 if profile in SIMPLE else 420 if profile == "airplane" else 792
        baseline, rows = load_csv(directory / "flight.csv", profile, end)
        checks.update(disabled=all(row["status"] == "off" for row in baseline),
                      pilot=all(row["pilot"] == "true" for row in rows[:end]),
                      dismounted="[LAB] R dismount, passenger=false" in log
                      and any(row["pilot"] == "false" for row in rows[end+22:end+43]),
                      released=rows[-1]["status"] == "board" and rows[-1]["axes"] == "false")
        if profile in SIMPLE:
            checks["unsupported"] = all(row["status"] == "unsupported" and row["axes"] == "false"
                                        for row in rows[:end])
        else:
            result["active_after_ticks"] = delay(rows[:end], "status", "active")
            checks["control"] = all(row["axes"] == "true" and row["status"] == "active"
                                    for row in rows[6:end])
            if not checks["pilot"]:
                result["warning"] = "Lost pilot telemetry during scenario"
            elif profile == "airplane":
                result.update(airplane(rows, checks))
                if "flightassistant" in mods:
                    result["flightassistant"] = assistant_roll(log, rows, checks)
            else:
                version = re.match(r"(\d+)\.(\d+)\.(\d+)", mods.get("mcoo_like_jagger", ""))
                release_relaxes = version is not None and tuple(map(int, version.groups())) >= (1, 0, 4)
                result.update(rotor(rows, checks, profile.endswith("_nostrafe"), release_relaxes))
    result["passed"] = all(checks.values())
    return profile, result


def collect(root, wanted):
    results, skipped = {}, []
    def timestamp(path):
        suffix = path.name.rsplit("-", 1)[-1]
        return int(suffix) if suffix.isdigit() else 0
    for directory in sorted(root.glob("*"), key=timestamp, reverse=True):
        if not directory.is_dir() or directory.name.split("-")[0] not in wanted:
            continue
        try:
            profile, result = analyze(directory)
        except (OSError, ValueError, KeyError, TypeError, csv.Error, ArithmeticError) as exc:
            skipped.append(dict(run=directory.name, reason=str(exc)))
            continue
        if profile in wanted:
            results.setdefault(profile, result)
    return dict(results=dict(sorted(results.items())), missing=sorted(wanted - results.keys()), skipped=skipped)


def summary(report):
    for profile, r in report["results"].items():
        failures = [k for k, passed in r["checks"].items() if not passed]
        print(r["run"], "通过" if not failures else "需核查 " + ", ".join(failures))
        if "first_hover_ticks" in r:
            print(f"  两次稳定用时 {r['first_hover_ticks']} / {r['second_hover_ticks']} tick，"
                  f"末 100 tick 距 t392 最大 {r['tail_max_distance_from_t392']} 格，"
                  f"最大 |vy| {r['tail_max_abs_vy']:.7f} 格/tick，末航向 {r['final_yaw']}°，"
                  f"断油后 {r['fuel_pause_ticks']} tick 暂停，末段 {r['final_assist']}")
        if "roll_degrees" in r:
            print(f"  累计右滚 {r['roll_degrees']}°，松键保持 {r['held_roll']}°，"
                  f"回正误差 {r['level_max_abs_deg']}°，偏航变化 {r['yaw_deltas']}°")
            print("  各视角方向误差中位数（度）", r["median_camera_basis_error_deg"])
            for view, fa in r.get("flightassistant", {}).items():
                print(f"  FA {view} 采样就绪 {fa['ready']}/{fa['samples']}，"
                      f"连续横滚同 tick 及滞后 1–3 tick 误差中位数（度）"
                      f" {fa.get('median_abs_error_deg_lags_0_to_3', '无有效采样')}")
    if report["missing"]:
        print("尚无完整记录", ", ".join(report["missing"]))
    if report["skipped"]:
        print("已跳过未完成或无效记录", len(report["skipped"]))


if __name__ == "__main__":
    if not sys.stdout.isatty():
        sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*", help="optional fixture names")
    parser.add_argument("--runs", type=Path, default=ROOT / ".sandbox/runs")
    parser.add_argument("--json", action="store_true", help="print machine-readable JSON")
    parser.add_argument("--strict", action="store_true", help="exit 1 on missing or failed requested scenarios")
    args = parser.parse_args()
    if set(args.profiles) - PROFILES:
        parser.error("Unknown profile. Options: " + ", ".join(sorted(PROFILES)))
    report = collect(args.runs, set(args.profiles) or PROFILES)
    if args.json:
        print(json.dumps(report, ensure_ascii=False, indent=2, allow_nan=False))
    else:
        summary(report)
    if args.strict and (report["missing"] or not all(r["passed"] for r in report["results"].values())):
        sys.exit(1)
