from docx import Document
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches, Pt, RGBColor


OUT = r"C:\Games\banking-tech-lab-customer-module_Sharanya_final\verification\Banking_Module_Verification_2026-10-16.docx"


def shade(cell, color):
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:fill"), color)
    tc_pr.append(shd)


def borders(cell):
    tc_pr = cell._tc.get_or_add_tcPr()
    edge_set = OxmlElement("w:tcBorders")
    for edge in ("top", "left", "bottom", "right"):
        tag = OxmlElement(f"w:{edge}")
        tag.set(qn("w:val"), "single")
        tag.set(qn("w:sz"), "4")
        tag.set(qn("w:color"), "D9D9D9")
        edge_set.append(tag)
    tc_pr.append(edge_set)


def pad(cell):
    tc_pr = cell._tc.get_or_add_tcPr()
    mar = OxmlElement("w:tcMar")
    for side in ("top", "bottom", "left", "right"):
        element = OxmlElement(f"w:{side}")
        element.set(qn("w:w"), "90")
        element.set(qn("w:type"), "dxa")
        mar.append(element)
    tc_pr.append(mar)


def table(headers, rows, widths):
    t = doc.add_table(rows=1, cols=len(headers))
    t.autofit = False
    for i, header in enumerate(headers):
        c = t.rows[0].cells[i]
        c.width = Inches(widths[i])
        c.text = header
        shade(c, "E8EEF5")
        borders(c)
        pad(c)
        c.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
        for run in c.paragraphs[0].runs:
            run.bold = True
            run.font.size = Pt(9)
    for n, row in enumerate(rows):
        cells = t.add_row().cells
        for i, value in enumerate(row):
            c = cells[i]
            c.width = Inches(widths[i])
            c.text = str(value)
            borders(c)
            pad(c)
            if n % 2:
                shade(c, "F7F9FC")
            c.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            for p in c.paragraphs:
                p.paragraph_format.space_after = Pt(0)
                for run in p.runs:
                    run.font.size = Pt(8.5)
    doc.add_paragraph().paragraph_format.space_after = Pt(0)
    return t


def bullet(text):
    p = doc.add_paragraph(style="List Bullet")
    p.add_run(text)
    p.paragraph_format.space_after = Pt(4)


doc = Document()
sec = doc.sections[0]
sec.top_margin = Inches(0.72)
sec.bottom_margin = Inches(0.68)
sec.left_margin = Inches(0.8)
sec.right_margin = Inches(0.8)

styles = doc.styles
styles["Normal"].font.name = "Aptos"
styles["Normal"].font.size = Pt(9.5)
styles["Normal"].paragraph_format.space_after = Pt(6)
styles["Normal"].paragraph_format.line_spacing = 1.12
for style_name, size, before, after in [("Title", 19, 0, 10), ("Heading 1", 12, 14, 6), ("Heading 2", 10, 9, 4)]:
    st = styles[style_name]
    st.font.name = "Aptos Display" if style_name == "Title" else "Aptos"
    st.font.size = Pt(size)
    st.font.bold = True
    st.font.color.rgb = RGBColor(0, 0, 0)
    st.paragraph_format.space_before = Pt(before)
    st.paragraph_format.space_after = Pt(after)
title_properties = styles["Title"].element.get_or_add_pPr()
for border in title_properties.findall(qn("w:pBdr")):
    title_properties.remove(border)

doc.add_paragraph("Banking Module Implementation and Verification Report", style="Title")
p = doc.add_paragraph()
p.add_run("16 October 2026  |  Java 21  |  Angular 21  |  Local MySQL and H2 test profile")
p.paragraph_format.space_after = Pt(11)

doc.add_paragraph(
    "The current backend passed all 77 automated tests, and the Angular production build completed. "
    "Live HTTP checks confirmed login and authorized reads for all three roles, customer registration and KYC onboarding, "
    "officer review and activation, and rejection of expired JWTs. No failing application behavior was found in these checks. "
    "Frontend unit tests are not configured, and email and phone ownership are not proven by OTP or delivery confirmation."
)

doc.add_paragraph("Recent additions", style="Heading 1")
bullet("Added an integration test that sends a signed expired admin JWT to POST /api/auth/users and asserts HTTP 401 and no new user row.")
bullet("Added a login to Customer integration test that extracts the JWT from POST /api/auth/login, uses it to self onboard, and reads GET /api/customer/profile.")

doc.add_paragraph("Implemented behavior reviewed", style="Heading 1")
doc.add_paragraph(
    "Registration validates email and phone formats and checks matching passwords in the Angular form. Customers provide their registered phone at login. "
    "The backend stores BCrypt password hashes, issues signed JWTs, blocks a username for three minutes after three failed login attempts, "
    "and rejects missing, invalid or expired bearer tokens. Customer KYC email and mobile must match registration values. "
    "Role rules, customer ownership checks, PII masking, officer verification, admin account management and classification management are present. "
    "The UI includes eye icons for password visibility and a one minute inactivity logout timer. The home page no longer includes the FD calculator."
)

doc.add_paragraph("Automated checks", style="Heading 1")
table(
    ["Check", "Result", "Evidence"],
    [
        ("Backend suite on Java 21", "77 passed; 0 failed; 0 errors", "mvnw.cmd test; 8 test classes"),
        ("Customer integration", "20 passed", "Login JWT, onboarding, ownership, role rules, masking, activation and history"),
        ("User management integration", "9 passed", "Admin provisioning; customer and officer denial; missing, invalid and expired JWT"),
        ("JWT unit tests", "8 passed", "Claims, expiry, signature validation and key handling"),
        ("Frontend production build", "Passed", "npm run build; generated dist/frontend"),
        ("Frontend unit tests", "Unavailable", "npm test: Cannot determine project or target for command"),
    ],
    [2.08, 1.58, 3.23],
)

doc.add_paragraph("Evidence locations", style="Heading 1")
doc.add_paragraph(
    "Backend run log: backend/docs/backend-full-test-2026-10-16.log. "
    "Six feature rerun log: backend/docs/backend-six-features-2026-10-16.log. "
    "Frontend build log: frontend/build-verification-2026-10-16.log. "
    "Six feature build log: frontend/build-six-features-2026-10-16.log. "
    "Frontend test command log: frontend/frontend-test-2026-10-16.log. "
    "New tests: backend/src/test/java/com/example/demo/security/UserManagementSecurityIntegrationTest.java "
    "and backend/src/test/java/com/example/demo/customer/CustomerModuleSecurityIntegrationTest.java."
)

live_heading = doc.add_paragraph("Live HTTP checks", style="Heading 1")
live_heading.paragraph_format.page_break_before = True
table(
    ["Role or path", "Observed result"],
    [
        ("ADMIN", "Login 200; own identity 200; customer search 200; classification list 200; customer self profile 403."),
        ("BANK_OFFICER", "Login 200; own identity 200; customer search 200; classification list 200; customer self profile 403."),
        ("CUSTOMER", "Registration 201; login 200; own identity 200; profile before KYC 404; onboarding 201; own profile 200; staff search 403."),
        ("Officer review", "Customer read 200 with masked ID; explicit unmask read 200; activation 200 with ACTIVE status."),
    ],
    [1.4, 5.49],
)

doc.add_paragraph("Verification of six requested items", style="Heading 1")
table(
    ["Item", "Result", "Check performed"],
    [
        ("Phone at login", "Pass", "Customer wrong phone returned 401; matching phone and password returned 200. The login form has a customer phone field."),
        ("KYC contact match", "Pass with limit", "Wrong email and wrong phone each returned 400; matching registered values returned 201. No email or SMS ownership code exists."),
        ("Three failed logins", "Pass", "Three wrong passwords returned 401; the next correct password returned 429. After 182 seconds, the correct password returned 200."),
        ("JWT expiration", "Pass", "Valid signed bearer token returned 200; expired signed token returned 401. The expired token endpoint integration test passed."),
        ("Password eye icons", "Pass", "In the browser, login password and both registration password fields changed from password to text when their eye buttons were clicked; login changed back to password."),
        ("One minute inactivity", "Pass", "The UI timer is set to 60,000 ms. An idle admin browser session redirected to /login?expired=1 and showed the session expired message."),
    ],
    [1.25, 0.88, 4.76],
)

doc.add_paragraph("Coverage and remaining work", style="Heading 1")
bullet("Email and phone are checked for syntax and matching KYC details. The application does not send or validate an email or SMS code, so possession of either address or number remains unverified.")
bullet("The login failure counter is held in server memory. It resets when the backend restarts and is not shared across multiple backend instances.")
bullet("The Angular build passed, but there are no frontend spec files or configured test target. Eye controls and idle logout were checked manually in the browser. Form errors and routing were reviewed in code; there is no repeatable automated browser suite.")
bullet("The backend suite uses an H2 test database. The live MySQL check covered representative paths for all roles, not every CRUD route or every UI screen. The remaining routes are covered to different degrees by the backend tests listed above.")

footer = sec.footer.paragraphs[0]
footer.alignment = WD_ALIGN_PARAGRAPH.RIGHT
footer.add_run("Verification report  |  16 October 2026").font.size = Pt(8)

doc.save(OUT)
print(OUT)
