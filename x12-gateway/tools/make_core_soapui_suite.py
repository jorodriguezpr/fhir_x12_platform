# Copyright 2026 Jose Rodriguez Arroyo
# Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
# SPDX-License-Identifier: Apache-2.0
"""
Builds the SoapUI project soapui-tests/core-conformance-soapui-project.xml: CAQH CORE conformance tests of the X12
gateway (CORE Connectivity Rule vC2.2.0 envelope, 270/271 005010X279A1, 276/277 005010X212), written for this
project against its fictitious CAQH test data (tools/caqh-test-data.json, loaded with load_caqh_test_data.py).

Every test is a raw SOAP 1.2 HTTP request; the expected answers follow the CORE rule and the X12 TR3s and the test
data. Project properties: endpoint, partnerUser, partnerPassword (set at run time, never saved).

  python tools/make_core_soapui_suite.py                  # writes the SoapUI project
  python tools/make_core_soapui_suite.py --probe <pw>     # sends every request with Python and checks it
"""
import html
import sys
import uuid
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "soapui-tests" / "core-conformance-soapui-project.xml"
ENDPOINT = "https://localhost:8443/icgrtcore/services/Core"
SENDER, RECEIVER = "SUBMITTER01", "990000001"
WSSE = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd"
PWTEXT = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText"

# SoapUI fills these at run time; the probe mode substitutes the same values
TODAY8, TODAY6, NOW4 = "${=new Date().format('yyyyMMdd')}", "${=new Date().format('yyMMdd')}", "${=new Date().format('HHmm')}"
PAYLOAD_ID = "${=java.util.UUID.randomUUID().toString()}"
TIMESTAMP = "${=java.time.OffsetDateTime.now().withNano(0).toString()}"

# fictitious test data (tools/caqh-test-data.json)
SAMPLE = ("SAMPLE PAYER", "990000001")
ABC = ("ABC INSURANCE", "12345")
NORTHSIDE = ("NORTHSIDE COMMUNITY HOSPITAL", "1990000022")
CLINIC_E = ("LAKESIDE MEDICAL CLINIC", "1990000055")


# ------------------------------------------------------------------ X12 builders

def interchange(gs_code, version, segments):
    """ISA/GS/ST ... SE/GE/IEA around the transaction segments (ST..SE count filled in)."""
    st = segments[0].split("*")[1]
    body = segments + [f"SE*{len(segments) + 1}*0001"]
    return "~".join([
        f"ISA*00*          *00*          *ZZ*{SENDER:<15}*ZZ*{RECEIVER:<15}*{TODAY6}*{NOW4}*^*00501*000000101*0*T*:",
        f"GS*{gs_code}*{SENDER}*{RECEIVER}*{TODAY8}*{NOW4}*101*X*{version}",
        *body, "GE*1*101", "IEA*1*000000101"]) + "~"


def x270(payer, member, dependent=None, provider=NORTHSIDE, trace="CORE270-1", eq="30", drop_payer_nm1=False):
    seg = ["ST*270*0001*005010X279A1", f"BHT*0022*13*{trace}*{TODAY8}*{NOW4}", "HL*1**20*1"]
    if not drop_payer_nm1:
        seg.append(f"NM1*PR*2*{payer[0]}*****PI*{payer[1]}")
    seg += ["HL*2*1*21*1", f"NM1*1P*2*{provider[0]}*****XX*{provider[1]}", f"HL*3*2*22*{1 if dependent else 0}"]
    last, first, member_id, dob = member
    sub = [f"TRN*1*{trace}*9{provider[1]}"] if not dependent else []
    sub.append(f"NM1*IL*1*{last}*{first}****MI*{member_id}")
    if dob:
        sub.append(f"DMG*D8*{dob}")
    if not dependent:
        sub += [f"DTP*291*D8*{TODAY8}", f"EQ*{eq}"]
    seg += sub
    if dependent:
        dlast, dfirst, ddob = dependent
        seg += ["HL*4*3*23*0", f"TRN*1*{trace}*9{provider[1]}", f"NM1*03*1*{dlast}*{dfirst}", f"DMG*D8*{ddob}",
                f"DTP*291*D8*{TODAY8}", f"EQ*{eq}"]
    return interchange("HS", "005010X279A1", seg)


def x276(payer, provider, member, claim, trace="CORE276-1"):
    last, first, member_id, dob, gender = member
    seg = ["ST*276*0001*005010X212", f"BHT*0010*13*{trace}*{TODAY8}*{NOW4}", "HL*1**20*1",
           f"NM1*PR*2*{payer[0]}*****PI*{payer[1]}", "HL*2*1*21*1", f"NM1*41*2*CORE TEST SUBMITTER*****46*{SENDER}",
           "HL*3*2*19*1", f"NM1*1P*2*{provider[0]}*****XX*{provider[1]}", "HL*4*3*22*0",
           f"DMG*D8*{dob}*{gender}", f"NM1*IL*1*{last}*{first}****MI*{member_id}", f"TRN*1*{trace}"]
    if claim.get("payerClaim"):
        seg.append(f"REF*1K*{claim['payerClaim']}")
    if claim.get("pcn"):
        seg.append(f"REF*EJ*{claim['pcn']}")
    if claim.get("charge") is not None:
        seg.append(f"AMT*T3*{claim['charge']}")
    seg.append(f"DTP*472*RD8*{claim['from']}-{claim['to']}")
    return interchange("HR", "005010X212", seg)


# ------------------------------------------------------------------ SOAP envelope

def envelope(payload_type="X12_270_Request_005010X279A1", payload="", mode="RealTime", drop=(), password="${#Project#partnerPassword}",
             security=True):
    fields = [("PayloadType", payload_type), ("ProcessingMode", mode), ("PayloadID", PAYLOAD_ID), ("TimeStamp", TIMESTAMP),
              ("SenderID", SENDER), ("ReceiverID", RECEIVER), ("CORERuleVersion", "2.2.0"), ("Payload", payload)]
    body = "".join(f"<{k}>{html.escape(v, quote=False)}</{k}>" for k, v in fields if k not in drop)
    header = (f'<soap:Header><wsse:Security soap:mustUnderstand="true" xmlns:wsse="{WSSE}"><wsse:UsernameToken>'
              f'<wsse:Username>${{#Project#partnerUser}}</wsse:Username><wsse:Password Type="{PWTEXT}">{password}</wsse:Password>'
              f'</wsse:UsernameToken></wsse:Security></soap:Header>') if security else ""
    return ('<soap:Envelope xmlns:soap="http://www.w3.org/2003/05/soap-envelope" '
            'xmlns:cor="http://www.caqh.org/SOAP/WSDL/CORERule2.2.0.xsd">'
            f'{header}<soap:Body><cor:COREEnvelopeRealTimeRequest>{body}</cor:COREEnvelopeRealTimeRequest></soap:Body></soap:Envelope>')


def ok_envelope(payload_type):
    return [f"<PayloadType>{payload_type}</PayloadType>", "<ErrorCode>Success</ErrorCode>"]


def error(code):
    return [f"<ErrorCode>{code}</ErrorCode>", "<ErrorMessage>"]


# ------------------------------------------------------------------ the tests: (name, request, contains, not contains)

ELENA = ("RIVERA", "ELENA", "70000000117", "19830817")
VALID_270 = x270(SAMPLE, ELENA)

ENVELOPE = [
    ("Valid request is answered with Success", envelope(payload=VALID_270),
     ok_envelope("X12_271_Response_005010X279A1") + [f"<SenderID>{RECEIVER}</SenderID>", f"<ReceiverID>{SENDER}</ReceiverID>",
                                                     "<CORERuleVersion>2.2.0</CORERuleVersion>"], ["<ErrorCode>PayloadTypeRequired"]),
    ("Batch processing mode is refused", envelope(payload=VALID_270, mode="Batch"), error("ProcessingModeNotSupported"), []),
    ("Missing PayloadType", envelope(payload=VALID_270, drop=("PayloadType",)), error("PayloadTypeRequired"), []),
    ("Unknown PayloadType", envelope(payload_type="X12_837_Request_005010X222A1", payload=VALID_270), error("PayloadTypeNotUnderstood"), []),
    ("Missing PayloadID", envelope(payload=VALID_270, drop=("PayloadID",)), error("PayloadIDRequired"), []),
    ("Missing TimeStamp", envelope(payload=VALID_270, drop=("TimeStamp",)), error("TimeStampRequired"), []),
    ("Missing SenderID", envelope(payload=VALID_270, drop=("SenderID",)), error("SenderIDRequired"), []),
    ("Missing ReceiverID", envelope(payload=VALID_270, drop=("ReceiverID",)), error("ReceiverIDRequired"), []),
    ("Missing CORERuleVersion", envelope(payload=VALID_270, drop=("CORERuleVersion",)), error("CORERuleVersionRequired"), []),
    ("Missing Payload", envelope(payload=VALID_270, drop=("Payload",)), error("PayloadRequired"), []),
    ("Wrong partner password is a SOAP fault", envelope(payload=VALID_270, password="not-the-password"),
     ["FailedAuthentication", "Fault"], ["<ErrorCode>"]),
    ("No WS-Security header is a SOAP fault", envelope(payload=VALID_270, security=False), ["FailedAuthentication", "Fault"], ["<ErrorCode>"]),
]

E271 = ok_envelope("X12_271_Response_005010X279A1")
ELIGIBILITY = [
    ("Subscriber with active coverage", envelope(payload=VALID_270),
     E271 + ["ST*271*", "NM1*IL*1*RIVERA*ELENA", "MI*70000000117", "EB*1*", "TRN*2*CORE270-1"], ["AAA*"]),
    ("Dependent with own member id, asked as subscriber",
     envelope(payload=x270(SAMPLE, ("MORALES RIVERA", "GABRIEL", "70000000115", "20050310"), trace="CORE270-2")),
     E271 + ["NM1*IL*1*MORALES RIVERA*GABRIEL", "MI*70000000115", "EB*1*"], ["AAA*"]),
    ("Dependent in the 2000D loop of the subscriber",
     envelope(payload=x270(SAMPLE, ELENA, dependent=("CASTRO RIVERA", "SOFIA", "20080722"), trace="CORE270-3")),
     E271 + ["NM1*03*1*CASTRO RIVERA*SOFIA", "EB*1*"], ["AAA*"]),
    ("Unknown member id: AAA 72", envelope(payload=x270(SAMPLE, ("RIVERA", "ELENA", "79999999999", "19830817"), trace="CORE270-4")),
     E271 + ["AAA*N**72*C"], ["EB*1*"]),
    ("Last name does not match: AAA 73", envelope(payload=x270(SAMPLE, ("RIVERS", "ELENA", "70000000117", "19830817"), trace="CORE270-5")),
     E271 + ["AAA*N**73*C"], ["EB*1*"]),
    ("Date of birth does not match: AAA 71", envelope(payload=x270(SAMPLE, ("RIVERA", "ELENA", "70000000117", "19830818"), trace="CORE270-6")),
     E271 + ["AAA*N**71*C"], ["EB*1*"]),
    ("Neither first name nor date of birth: AAA 58", envelope(payload=x270(SAMPLE, ("RIVERA", "", "70000000117", None), trace="CORE270-7")),
     E271 + ["AAA*N**58*C"], ["EB*1*"]),
    ("Coverage that has ended: EB 6", envelope(payload=x270(SAMPLE, ("DOE", "JOHN", "123456789012", "19800101"), trace="CORE270-8")),
     E271 + ["EB*6*"], ["EB*1*"]),
    ("Unknown payer: AAA 79", envelope(payload=x270(("UNKNOWN PAYER", "999999999"), ELENA, trace="CORE270-9")),
     E271 + ["AAA*N**79*"], ["EB*1*"]),
    ("Invalid 270 (no payer NM1): 999 reject", envelope(payload=x270(SAMPLE, ELENA, trace="CORE270-10", drop_payer_nm1=True)),
     ok_envelope("X12_999_Response_005010X231A1") + ["ST*999*", "IK5*R", "AK9*R"], ["ST*271*"]),
]

E277 = ok_envelope("X12_277_Response_005010X212")
LAURA = ("BENNETT CRUZ", "LAURA", "7000000000106", "19630702", "U")
CLAIM_B = {"payerClaim": "224952358", "pcn": "0000000366", "charge": "40", "from": "20160130", "to": "20160130"}
ISAAC = ("PALMER REYES", "ISAAC", "700000112", "19850710", "M")
CLAIM_E = {"payerClaim": "711406759", "pcn": "110803014094", "charge": "250", "from": "20110607", "to": "20110622"}
CLAIM_STATUS = [
    ("Finalized claim found by payer claim number: STC F1", envelope("X12_276_Request_005010X212", x276(SAMPLE, NORTHSIDE, LAURA, CLAIM_B)),
     E277 + ["ST*277*", "TRN*2*CORE276-1", "STC*F1:1", "REF*1K*224952358"], ["D0:"]),
    ("Claim found by patient control number only", envelope("X12_276_Request_005010X212",
     x276(SAMPLE, NORTHSIDE, LAURA, {"pcn": "0000000366", "from": "20160130", "to": "20160130"}, trace="CORE276-2")),
     E277 + ["STC*F1:1", "TRN*2*CORE276-2"], ["D0:"]),
    ("Pending claim: STC P0", envelope("X12_276_Request_005010X212", x276(ABC, CLINIC_E, ISAAC, CLAIM_E, trace="CORE276-3")),
     E277 + ["STC*P0:187", "REF*1K*711406759"], ["D0:"]),
    ("Unknown claim number: STC D0:599", envelope("X12_276_Request_005010X212",
     x276(SAMPLE, NORTHSIDE, LAURA, {"payerClaim": "999999999", "from": "20160130", "to": "20160130"}, trace="CORE276-4")),
     E277 + ["STC*D0:599"], ["STC*F1"]),
    ("No claim on those dates: STC D0:35", envelope("X12_276_Request_005010X212",
     x276(SAMPLE, NORTHSIDE, LAURA, {"from": "20190101", "to": "20190131"}, trace="CORE276-5")),
     E277 + ["STC*D0:35"], ["STC*F1"]),
    ("Unknown subscriber: STC D0:26 IL", envelope("X12_276_Request_005010X212",
     x276(SAMPLE, NORTHSIDE, ("NOBODY", "NONE", "79999999999", "19700101", "U"), CLAIM_B, trace="CORE276-6")),
     E277 + ["STC*D0:26:IL"], ["STC*F1"]),
    ("Unknown provider: STC E0:24 1P", envelope("X12_276_Request_005010X212",
     x276(SAMPLE, ("UNKNOWN CLINIC", "1990000998"), LAURA, CLAIM_B, trace="CORE276-7")),
     E277 + ["E0:24:1P"], ["STC*F1"]),
    ("Unknown payer: STC E0:24 PR", envelope("X12_276_Request_005010X212",
     x276(("UNKNOWN PAYER", "999999999"), NORTHSIDE, LAURA, CLAIM_B, trace="CORE276-8")),
     E277 + ["E0:24:PR"], ["STC*F1"]),
]

TEST_CASES = [
    ("CORE envelope (Connectivity Rule vC2.2.0)", ENVELOPE),
    ("270-271 eligibility (005010X279A1)", ELIGIBILITY),
    ("276-277 claim status (005010X212)", CLAIM_STATUS),
]


# ------------------------------------------------------------------ SoapUI project

def x(s):
    return html.escape(s, quote=True)


def cdata(s):
    return "<![CDATA[" + s.replace("]]>", "]]]]><![CDATA[>") + "]]>"


def assertion(kind, name, token=None, extra=""):
    aid = uuid.uuid4()
    if kind in ("Simple Contains", "Simple NotContains"):
        cfg = f"<con:configuration><token>{x(token)}</token><ignoreCase>false</ignoreCase><useRegEx>false</useRegEx></con:configuration>"
    else:
        cfg = f"<con:configuration>{extra}</con:configuration>"
    return f'<con:assertion type="{kind}" name="{x(name)}" id="{aid}">{cfg}</con:assertion>'


def step(name, request, contains, not_contains):
    sid, rid = uuid.uuid4(), uuid.uuid4()
    asserts = [assertion("Response SLA Assertion", "Response SLA", extra="<SLA>10000</SLA>")]
    asserts += [assertion("Simple Contains", f"Contains {t}", t) for t in contains]
    asserts += [assertion("Simple NotContains", f"Not {t}", t) for t in not_contains]
    return (f'<con:testStep type="httprequest" name="{x(name)}" id="{sid}"><con:settings/>'
            f'<con:config method="POST" xsi:type="con:HttpRequest" id="{rid}" name="{x(name)}" postQueryString="false" '
            f'mediaType="application/soap+xml; charset=utf-8" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">'
            f'<con:settings/><con:endpoint>${{#Project#endpoint}}</con:endpoint><con:request>{cdata(request)}</con:request>'
            + "".join(asserts) +
            '<con:credentials><con:authType>No Authorization</con:authType></con:credentials>'
            '<con:jmsConfig JMSDeliveryMode="PERSISTENT"/><con:jmsPropertyConfig/><con:parameters/></con:config></con:testStep>')


def project():
    cases = []
    for cname, tests in TEST_CASES:
        steps = "".join(step(*t) for t in tests)
        cases.append(f'<con:testCase id="{uuid.uuid4()}" failOnError="false" failTestCaseOnErrors="true" keepSession="false" '
                     f'maxResults="0" name="{x(cname)}" searchProperties="true"><con:settings/>{steps}<con:properties/></con:testCase>')
    props = "".join(f"<con:property><con:name>{k}</con:name><con:value>{x(v)}</con:value></con:property>"
                    for k, v in (("endpoint", ENDPOINT), ("partnerUser", "test_270"), ("partnerPassword", "")))
    header = ("<!--\n  Copyright 2026 Jose Rodriguez Arroyo\n  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - "
              "https://github.com/jorodriguezpr - https://microrepair.net\n  SPDX-License-Identifier: Apache-2.0\n"
              "  CAQH CORE conformance tests of the X12 gateway, generated by tools/make_core_soapui_suite.py.\n"
              "  Test data: tools/caqh-test-data.json (fictitious). Set partnerPassword at run time; never save it here.\n-->\n")
    return ('<?xml version="1.0" encoding="UTF-8"?>\n' + header +
            f'<con:soapui-project id="{uuid.uuid4()}" activeEnvironment="Default" name="X12 gateway CORE conformance" '
            'resourceRoot="" soapui-version="5.9.0" abortOnError="false" runType="SEQUENTIAL" xmlns:con="http://eviware.com/soapui/config">'
            f'<con:settings/><con:testSuite id="{uuid.uuid4()}" name="CAQH CORE conformance"><con:settings/><con:runType>SEQUENTIAL</con:runType>'
            + "".join(cases) + f'<con:properties/></con:testSuite><con:properties>{props}</con:properties>'
            '<con:wssContainer/><con:oAuth2ProfileContainer/><con:oAuth1ProfileContainer/></con:soapui-project>\n')


# ------------------------------------------------------------------ probe (python, without SoapUI)

def probe(password):
    import datetime
    import ssl
    import urllib.error
    import urllib.request
    now = datetime.datetime.now()
    subs = {TODAY8: now.strftime("%Y%m%d"), TODAY6: now.strftime("%y%m%d"), NOW4: now.strftime("%H%M"),
            "${#Project#partnerUser}": "test_270", "${#Project#partnerPassword}": html.escape(password)}
    ctx = ssl.create_default_context()
    ctx.check_hostname, ctx.verify_mode = False, ssl.CERT_NONE   # local development certificate
    failed = 0
    for cname, tests in TEST_CASES:
        print(f"== {cname}")
        for name, request, contains, not_contains in tests:
            body = request.replace(PAYLOAD_ID, str(uuid.uuid4())).replace(TIMESTAMP, now.astimezone().replace(microsecond=0).isoformat())
            for k, v in subs.items():
                body = body.replace(k, v)
            req = urllib.request.Request(ENDPOINT, data=body.encode(), headers={"Content-Type": "application/soap+xml; charset=utf-8"})
            try:
                text = urllib.request.urlopen(req, context=ctx, timeout=60).read().decode()
            except urllib.error.HTTPError as e:
                text = e.read().decode()
            text = html.unescape(text)
            missing = [t for t in contains if html.unescape(t) not in text]
            present = [t for t in not_contains if html.unescape(t) in text]
            status = "ok" if not missing and not present else "FAIL"
            failed += status == "FAIL"
            print(f"  [{status}] {name}" + (f"  missing={missing}" if missing else "") + (f"  unexpected={present}" if present else ""))
            if status == "FAIL":
                segs = [s for s in text.replace("\n", "").split("~") if s[:3] in ("AAA", "EB*", "STC", "IK3", "IK5", "AK9", "NM1", "ST*")]
                print("        got:", " | ".join(s[-60:] for s in segs[:8]) or text[:300])
    print("failed:", failed)
    return failed


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "--probe":
        sys.exit(1 if probe(sys.argv[2]) else 0)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(project(), encoding="utf-8")
    n = sum(len(t) for _, t in TEST_CASES)
    a = sum(1 + len(c) + len(nc) for _, t in TEST_CASES for _, _, c, nc in t)
    print(f"{OUT}: {len(TEST_CASES)} test cases, {n} steps, {a} assertions")
