import re
BLOCKED=("com.google.android.apps.wallet","com.google.android.apps.walletnfcrel","com.google.android.apps.nbu.paisa.user","com.phonepe","com.paytm","net.one97.paytm","com.paypal.android.p2pmobile","com.sbi","com.icicibank","com.hdfcbank","com.axis.mobile","com.kotak.bank","com.kotak.mobilebanking","com.federalbank.mobile.android","com.canarabank.mobility","com.bankofbaroda.mconnect","com.idbibank")
FINANCIAL=re.compile(r"(?:\b(payment|transfer money|banking|upi|send money|withdraw|deposit money|trade stocks|buy stocks|sell stocks|wire transfer|money transfer|cash transfer)\b|\b(kaasu|kasu|panam)\s+(anuppu|anupu|transfer|send)\b|\b(anuppu|anupu)\s+(kaasu|kasu|panam)\b|\b(send|transfer)\s+(kaasu|kasu|panam)\b|பணம்\s*(அனுப்பு|மாற்று|செலுத்து)|காசு\s*(அனுப்பு|மாற்று|செலுத்து))",re.I)
def is_blocked_package(package_name):
    p=package_name.strip().lower()
    return any(p==x or p.startswith(x+".") for x in BLOCKED)
def authorize_action(action,package_name=None):
    if package_name and is_blocked_package(package_name): return False,"Blocked: banking and payment apps are outside JARVIS control."
    if FINANCIAL.search(action): return False,"Blocked: JARVIS does not perform financial transactions."
    return True,"Allowed by basic action policy."
