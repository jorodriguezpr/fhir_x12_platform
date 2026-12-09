# Copyright 2026 Jose Rodriguez Arroyo
# Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
# SPDX-License-Identifier: Apache-2.0
"""
Loads the CAQH CORE test data set into the platform's FHIR store (one FHIR transaction, idempotent).

  python tools/load_caqh_test_data.py [--secrets PATH] [--fhir URL] [--token-url URL] [--dry-run] [--replace]

* All data comes from tools/caqh-test-data.json: payers, providers (by NPI), the benefit plan, members
  with their coverage, claims and claim statuses. All names and identifiers are fictitious.
* Every resource is a conditional update on a "caqh-test" identifier and carries the meta tag
  urn:fhir-portal:dataset|caqh-test, so running the loader again updates instead of duplicating.
* --replace first deletes every resource of the data set, plus the resources that refer to its patients
  (eligibility requests and responses, audit events, claims), and purges their history ($expunge).
  Use it when keys or identifiers in the JSON changed. A copy of what is deleted is written to the
  system temp folder first.

Authentication: client credentials of the platform's fhir-system client (systemClientSecret in the
Keycloak local-secrets.json). Nothing secret is printed.
"""
import argparse, json, os, re, sys, tempfile, time, urllib.error, urllib.parse, urllib.request, uuid

HERE = os.path.dirname(os.path.abspath(__file__))
TAG = {"system": "urn:fhir-portal:dataset", "code": "caqh-test"}
KEY = "urn:fhir-portal:caqh-test"
NPI = "http://hl7.org/fhir/sid/us-npi"
X = {
    "member": "urn:fhir-portal:member-id", "pcn": "urn:fhir-portal:patient-control-number",
    "trace": "urn:fhir-portal:clearinghouse-trace", "payerClaim": "urn:fhir-portal:payer-claim-control-number",
    "service": "https://x12.org/codes/service-type-codes", "period": "https://x12.org/codes/time-period-qualifiers",
    "category": "https://x12.org/codes/claim-status-category-codes", "status": "https://x12.org/codes/claim-status-codes",
    "entity": "https://x12.org/codes/entity-identifier-codes", "cpt": "http://www.ama-assn.org/go/cpt",
    "rev": "https://www.nubc.org/CodeSystem/RevenueCodes", "tob": "https://www.nubc.org/CodeSystem/TypeOfBill",
    "info": "http://hl7.org/fhir/us/carin-bb/CodeSystem/C4BBSupportingInfoType",
    "extStatus": "urn:fhir-portal:StructureDefinition/x12-claim-status",
    "extLine": "urn:fhir-portal:StructureDefinition/line-item-control-number",
}
ORG_TYPE = "http://terminology.hl7.org/CodeSystem/organization-type"
ADJ = "http://terminology.hl7.org/CodeSystem/adjudication"


def cc(system, code, display=None):
    c = {"system": system, "code": code}
    if display:
        c["display"] = display
    return {"coding": [c]}


def money(v):
    return {"value": v, "currency": "USD"}


def status_ext(stc01):
    parts = stc01.split(":")
    ext = [{"url": "category", "valueCoding": {"system": X["category"], "code": parts[0]}},
           {"url": "status", "valueCoding": {"system": X["status"], "code": parts[1]}}]
    if len(parts) > 2:
        ext.append({"url": "entity", "valueCoding": {"system": X["entity"], "code": parts[2]}})
    return {"url": X["extStatus"], "extension": ext}


# ---------------------------------------------------------------- bundle
class Bundle:
    def __init__(self):
        self.entries, self.urls = [], {}

    def put(self, rtype, key, resource):
        url = self.urls.setdefault((rtype, key), "urn:uuid:" + str(uuid.uuid4()))
        resource["resourceType"] = rtype
        resource.setdefault("meta", {})["tag"] = [TAG]
        resource["identifier"] = [{"system": KEY, "value": rtype + "/" + key}] + resource.get("identifier", [])
        self.entries.append({"fullUrl": url, "resource": resource,
                             "request": {"method": "PUT", "url": rtype + "?identifier=" + urllib.parse.quote(KEY + "|" + rtype + "/" + key, safe="")}})
        return url

    def ref(self, rtype, key):
        return {"reference": self.urls[(rtype, key)]}

    def json(self):
        return {"resourceType": "Bundle", "type": "transaction", "entry": self.entries}


def build(data):
    b = Bundle()
    for p in data["payers"]:
        b.put("Organization", "payer-" + p["key"], {"active": True, "name": p["name"],
              "type": [cc(ORG_TYPE, "ins", "Insurance Company")],
              "identifier": [{"system": s, "value": v} for s, v in p["identifiers"]]})
    kinds = {}
    for pr in data["providers"]:
        ident = [{"system": NPI, "value": pr["npi"]}]
        if pr["kind"] == "practitioner":
            kinds[pr["npi"]] = "Practitioner"
            b.put("Practitioner", "npi-" + pr["npi"], {"active": True, "identifier": ident,
                  "name": [{"family": pr["family"], "given": pr["given"]}]})
        else:
            kinds[pr["npi"]] = "Organization"
            b.put("Organization", "npi-" + pr["npi"], {"active": True, "name": pr["name"], "identifier": ident,
                  "type": [cc(ORG_TYPE, "prov", "Healthcare Provider")]})
    for pl in data["plans"]:
        benefits = []
        for be in pl["benefits"]:
            item = {"type": cc(X["service"], be["type"])}
            if be.get("term"):
                item["limit"] = [{"code": cc(X["period"], be["term"])}]
            benefits.append(item)
        b.put("InsurancePlan", pl["key"], {"status": "active", "name": pl["name"],
              "identifier": [{"value": pl["key"]}], "ownedBy": b.ref("Organization", "payer-" + pl["payer"]),
              "coverage": [{"type": cc("http://terminology.hl7.org/CodeSystem/v3-ActCode", "HIP", "health insurance plan policy"),
                            "benefit": benefits}]})
    for m in data["members"]:
        res = {"active": True, "name": [{"family": m["family"], "given": m["given"]}], "gender": m.get("gender", "unknown")}
        if m.get("dob"):
            res["birthDate"] = m["dob"]
        if m.get("address"):
            a = m["address"]
            res["address"] = [{"line": [a[0]], "city": a[1], "state": a[2], "postalCode": a[3]}]
        b.put("Patient", m["key"], res)
    for m in data["members"]:
        cls = [{"type": cc("http://terminology.hl7.org/CodeSystem/coverage-class", t), "value": m[t]}
               for t in ("group", "plan") if m.get(t)]
        res = {"status": m.get("status", "active"), "subscriberId": m["policy"],
               "beneficiary": b.ref("Patient", m["key"]), "subscriber": b.ref("Patient", m.get("subscriber", m["key"])),
               "relationship": cc("http://terminology.hl7.org/CodeSystem/subscriber-relationship", m["relationship"]),
               "payor": [b.ref("Organization", "payer-" + m["payer"])], "period": {"start": m["start"]}}
        if m.get("end"):
            res["period"]["end"] = m["end"]
        if cls:
            res["class"] = cls
        if m.get("memberId"):
            res["identifier"] = [{"system": X["member"], "value": m["memberId"],
                                  "type": cc("http://terminology.hl7.org/CodeSystem/v2-0203", "MB", "Member Number")}]
        if m.get("deductible") is not None:
            res["costToBeneficiary"] = [{"type": cc("http://terminology.hl7.org/CodeSystem/coverage-copay-type", "deductible"),
                                         "valueMoney": money(m["deductible"])}]
        b.put("Coverage", m["key"], res)
    members = {m["key"]: m for m in data["members"]}
    for c in data["claims"]:
        m = members[c["member"]]
        provider = b.ref(kinds[c["npi"]], "npi-" + c["npi"])
        items, ritems = [], []
        for seq, (qual, code, mods, charge, paid, units, start, end, lic, lstatus) in enumerate(c["lines"], 1):
            it = {"sequence": seq, "productOrService": cc(X["rev"] if qual == "NU" else X["cpt"], code),
                  "net": money(charge), "unitPrice": money(charge), "quantity": {"value": units}}
            if mods:
                it["modifier"] = [cc(X["cpt"], x) for x in mods]
            if end:
                it["servicedPeriod"] = {"start": start, "end": end}
            else:
                it["servicedDate"] = start
            if lic:
                it["extension"] = [{"url": X["extLine"], "valueString": lic}]
            items.append(it)
            ri = {"itemSequence": seq, "adjudication": [{"category": cc(ADJ, "submitted"), "amount": money(charge)},
                                                        {"category": cc(ADJ, "benefit"), "amount": money(paid)}]}
            if lstatus:
                ri["extension"] = [status_ext(lstatus)]
            ritems.append(ri)
        ids = []
        if c.get("pcn"):
            ids.append({"system": X["pcn"], "value": c["pcn"]})
        if c.get("trace"):
            ids.append({"system": X["trace"], "value": c["trace"]})
        claim = {"status": "active", "use": "claim", "created": c["start"],
                 "type": cc("http://terminology.hl7.org/CodeSystem/claim-type", "institutional" if c.get("billType") else "professional"),
                 "patient": b.ref("Patient", c["member"]), "insurer": b.ref("Organization", "payer-" + m["payer"]),
                 "provider": provider, "priority": cc("http://terminology.hl7.org/CodeSystem/processpriority", "normal"),
                 "billablePeriod": {"start": c["start"], "end": c["end"]},
                 "insurance": [{"sequence": 1, "focal": True, "coverage": b.ref("Coverage", c["member"])}],
                 "total": money(c["charge"]), "item": items, "identifier": ids}
        if c.get("billType"):
            claim["supportingInfo"] = [{"sequence": 1, "category": cc(X["info"], "typeofbill"), "code": cc(X["tob"], c["billType"])}]
        b.put("Claim", c["key"], claim)
        finalized = c["status"].startswith("F")
        resp = {"status": "active", "use": "claim", "created": c["created"],
                "type": claim["type"], "patient": b.ref("Patient", c["member"]),
                "insurer": b.ref("Organization", "payer-" + m["payer"]), "request": b.ref("Claim", c["key"]),
                "outcome": "complete" if finalized else "queued",
                "identifier": [{"system": X["payerClaim"], "value": c["payerClaim"]}],
                "extension": [status_ext(c["status"])], "item": ritems,
                "total": [{"category": cc(ADJ, "submitted"), "amount": money(c["charge"])}]}
        if finalized:
            resp["total"].append({"category": cc(ADJ, "benefit"), "amount": money(c["paid"] or 0)})
            if c.get("check"):
                resp["payment"] = {"type": cc("http://terminology.hl7.org/CodeSystem/ex-paymenttype", "complete"),
                                   "amount": money(c["paid"]), "date": c["checkDate"], "identifier": {"value": c["check"]}}
        b.put("ClaimResponse", c["key"], resp)
    return b


# ---------------------------------------------------------------- FHIR access
class Fhir:
    def __init__(self, base, token):
        self.base, self.token = base.rstrip("/"), token

    def call(self, method, path, body=None):
        url = path if path.startswith("http") else self.base + "/" + path
        req = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body is not None else None,
                                     headers={"Content-Type": "application/fhir+json", "Accept": "application/fhir+json",
                                              "Cache-Control": "no-cache", "Authorization": "Bearer " + self.token})
        with urllib.request.urlopen(req, timeout=300) as r:
            raw = r.read()
            return json.loads(raw) if raw else {}

    def search(self, query):
        """All resources of a search, following the paging links."""
        out, url = [], query + ("&" if "?" in query else "?") + "_count=200"
        while url:
            b = self.call("GET", url)
            out += [e["resource"] for e in b.get("entry", []) if e.get("search", {}).get("mode", "match") == "match"]
            url = next((l["url"] for l in b.get("link", []) if l["relation"] == "next"), None)
        return out


DATASET_TYPES = ["ClaimResponse", "Claim", "Coverage", "InsurancePlan", "Patient", "Practitioner", "Organization"]
# resources that refer to a data-set patient (created by $submit, by the X12 gateway or by hand)
PATIENT_REFERRERS = [("CoverageEligibilityResponse", "patient"), ("CoverageEligibilityRequest", "patient"),
                     ("AuditEvent", "patient"), ("ExplanationOfBenefit", "patient"),
                     ("ClaimResponse", "patient"), ("Claim", "patient")]


def replace_dataset(fhir):
    tag = urllib.parse.quote(TAG["system"] + "|" + TAG["code"], safe="")
    found = {}
    for t in DATASET_TYPES:
        for r in fhir.search(f"{t}?_tag={tag}"):
            found[t + "/" + r["id"]] = r
    patients = [k for k in found if k.startswith("Patient/")]
    for k in patients:
        for t, param in PATIENT_REFERRERS:
            for r in fhir.search(f"{t}?{param}={k}"):
                found.setdefault(t + "/" + r["id"], r)
    if not found:
        print("Nothing to replace")
        return
    backup = os.path.join(tempfile.gettempdir(), f"caqh-test-replaced-{time.strftime('%Y%m%d-%H%M%S')}.json")
    with open(backup, "w", encoding="utf-8") as f:
        json.dump({"resourceType": "Bundle", "type": "collection", "entry": [{"resource": r} for r in found.values()]}, f)
    print(f"Deleting {len(found)} resources (copy: {backup})")
    for attempt in range(5):
        tx = {"resourceType": "Bundle", "type": "transaction",
              "entry": [{"request": {"method": "DELETE", "url": k}} for k in found]}
        try:
            fhir.call("POST", "", tx)
            break
        except urllib.error.HTTPError as e:
            body = json.loads(e.read() or b"{}")
            text = " ".join(i.get("diagnostics", "") for i in body.get("issue", []))
            # "... First reference found was resource Type/id in path ..." -> delete that one too
            more = [m for m in re.findall(r"resource ([A-Za-z]+/[A-Za-z0-9\-.]+) in path", text) if m not in found]
            if not more or attempt == 4:
                sys.exit("FHIR server refused the delete: " + text[:600])
            for m in more:
                found[m] = fhir.call("GET", m)
    params = {"resourceType": "Parameters", "parameter": [{"name": "expungeDeletedResources", "valueBoolean": True},
                                                          {"name": "expungePreviousVersions", "valueBoolean": True}]}
    print(f"Deleted {len(found)} resources")
    try:
        for k in found:
            fhir.call("POST", k + "/$expunge", params)
        print("History purged ($expunge)")
    except urllib.error.HTTPError as e:
        if e.code not in (401, 403):
            raise
        # $expunge needs the fhir-admin role; deleted resources keep their history until an admin purges it
        print(f"History not purged ($expunge needs the fhir-admin role); the deleted resources are listed in {backup}")


def token(secrets_path, token_url):
    s = json.load(open(secrets_path, encoding="utf-8"))
    form = urllib.parse.urlencode({"grant_type": "client_credentials", "client_id": "fhir-system",
                                   "client_secret": s["systemClientSecret"], "scope": "system/*.cruds"}).encode()
    with urllib.request.urlopen(urllib.request.Request(token_url, data=form), timeout=30) as r:
        return json.loads(r.read())["access_token"]


def default_secrets():
    """The platform's keycloak/local-secrets.json: FHIR_KEYCLOAK_SECRETS, else beside this project
    (fhir-server/ in the platform repository, or the FHIR server's own folder next to it)."""
    if os.environ.get("FHIR_KEYCLOAK_SECRETS"):
        return os.environ["FHIR_KEYCLOAK_SECRETS"]
    gateway = os.path.dirname(HERE)
    candidates = [os.path.join(os.path.dirname(gateway), "fhir-server", "keycloak", "local-secrets.json"),
                  os.path.join(os.path.dirname(os.path.dirname(gateway)), "hapi-fhir-jpaserver-master", "keycloak", "local-secrets.json")]
    return next((c for c in candidates if os.path.exists(c)), candidates[0])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--secrets", default=default_secrets())
    ap.add_argument("--fhir", default="http://localhost:8080/fhir")
    ap.add_argument("--token-url", default="http://localhost:8180/realms/fhir/protocol/openid-connect/token")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--replace", action="store_true")
    a = ap.parse_args()
    data = json.load(open(os.path.join(HERE, "caqh-test-data.json"), encoding="utf-8"))
    bundle = build(data).json()
    counts = {}
    for e in bundle["entry"]:
        counts[e["resource"]["resourceType"]] = counts.get(e["resource"]["resourceType"], 0) + 1
    print("resources:", counts)
    if a.dry_run:
        return
    fhir = Fhir(a.fhir, token(a.secrets, a.token_url))
    if a.replace:
        replace_dataset(fhir)
    try:
        out = fhir.call("POST", "", bundle)
    except urllib.error.HTTPError as e:
        body = json.loads(e.read() or b"{}")
        sys.exit("FHIR server refused the transaction: " + "; ".join(i.get("diagnostics", "") for i in body.get("issue", []))[:600])
    status = {}
    for e in out.get("entry", []):
        k = e["response"]["status"].split()[0]
        status[k] = status.get(k, 0) + 1
    print("FHIR transaction:", status, "(201 created, 200 updated)")


if __name__ == "__main__":
    main()
