"""Optional HTTPS SOS gateway; local tests never contact an SMS provider."""
import base64
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import ssl
import threading
import time
import urllib.parse
import urllib.request
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TTL = 6 * 60 * 60
MAX_BODY = 16000
DB = os.environ.get('PROFILE_DB', 'profile-gateway.sqlite3')
TOKEN = os.environ.get('PROFILE_API_TOKEN', '')

def connect():
    db = sqlite3.connect(DB, timeout=10)
    db.execute('PRAGMA journal_mode=WAL')
    return db

def initialize():
    with connect() as db:
        db.execute('CREATE TABLE IF NOT EXISTS events (id TEXT PRIMARY KEY, fingerprint TEXT NOT NULL, payload TEXT NOT NULL, expires REAL NOT NULL)')
        db.execute('CREATE TABLE IF NOT EXISTS deliveries (event TEXT, number TEXT, state TEXT NOT NULL, tries INTEGER NOT NULL DEFAULT 0, next REAL NOT NULL DEFAULT 0, PRIMARY KEY(event, number))')

def recipient_hash(number):
    return base64.b64encode(hashlib.sha256(number.encode()).digest()).decode()[:24]

def validate(data):
    event_id = str(uuid.UUID(data['id']))
    created, expires = float(data['created']) / 1000, float(data['expires']) / 1000
    if not 0 < created <= time.time() + 120 or not created < expires <= created + TTL or expires <= time.time():
        raise ValueError('Expired or invalid event time')
    payload = data['payload']
    if not isinstance(payload, dict) or payload.get('demo', True):
        raise ValueError('Demo events cannot be submitted for delivery')
    contacts = payload.get('contacts', [])
    if not isinstance(contacts, list) or not 1 <= len(contacts) <= 8:
        raise ValueError('One to eight personal contacts required')
    numbers = []
    for contact in contacts:
        number = contact.get('number', '')
        if isinstance(number, str) and re.fullmatch(r'[0-9]{3}',number):
            continue
        if not isinstance(number, str) or not re.fullmatch(r'\+?[0-9]{7,15}', number):
            raise ValueError('Full personal numbers only; no short emergency numbers')
        numbers.append(number)
    if not numbers:
        raise ValueError('At least one ordinary SMS contact required')
    loc = payload.get('location')
    if loc is not None:
        if not isinstance(loc, dict) or not -90 <= float(loc['lat']) <= 90 or not -180 <= float(loc['lon']) <= 180:
            raise ValueError('Invalid location')
    return event_id, payload, sorted(set(numbers)), expires

def accept(data):
    event_id, payload, numbers, expires = validate(data)
    encoded = json.dumps(payload, sort_keys=True, separators=(',', ':'))
    fingerprint = hashlib.sha256(encoded.encode()).hexdigest()
    with connect() as db:
        existing = db.execute('SELECT fingerprint FROM events WHERE id=?', (event_id,)).fetchone()
        if existing and not hmac.compare_digest(existing[0], fingerprint):
            raise ValueError('Event ID conflict')
        db.execute('INSERT OR IGNORE INTO events VALUES(?,?,?,?)', (event_id, fingerprint, encoded, expires))
        for number in numbers:
            db.execute('INSERT OR IGNORE INTO deliveries(event,number,state) VALUES(?,?,?)', (event_id, number, 'queued'))
        rows = db.execute('SELECT number,state FROM deliveries WHERE event=?', (event_id,)).fetchall()
    sent = [recipient_hash(n) for n, state in rows if state == 'sent']
    return {'id': event_id, 'status': 'sent' if len(sent) == len(numbers) else 'queued', 'sentRecipients': sent}

def text_for(event_id, payload):
    loc = payload.get('location')
    location = f"https://maps.google.com/?q={loc['lat']},{loc['lon']} (vrijeme lokacije: {loc.get('time', 0)})" if loc else 'Lokacija nije dostupna.'
    return f'SOS: zena se nalazi u opasnosti. {location} ID: {event_id}'

def send_provider(number, message):
    account = os.environ.get('TWILIO_ACCOUNT_SID', '')
    token = os.environ.get('TWILIO_AUTH_TOKEN', '')
    sender = os.environ.get('TWILIO_FROM', '')
    if not account or not token or not sender:
        return False
    if not re.fullmatch(r'AC[a-fA-F0-9]{32}', account):
        return False
    body = urllib.parse.urlencode({'From': sender, 'To': '+387'+number[1:] if re.fullmatch(r'0[0-9]{8}', number) else number, 'Body': message}).encode()
    request = urllib.request.Request(f'https://api.twilio.com/2010-04-01/Accounts/{account}/Messages.json', data=body, method='POST')
    request.add_header('Authorization', 'Basic ' + base64.b64encode(f'{account}:{token}'.encode()).decode())
    with urllib.request.urlopen(request, timeout=10) as response:
        data = json.loads(response.read(MAX_BODY))
        if response.status == 201 and data.get('sid'):
            return True
        raise RuntimeError('Uncertain provider submission outcome')

def process_once(sender=send_provider):
    with connect() as db:
        rows = db.execute("SELECT e.id,e.payload,d.number,d.tries FROM events e JOIN deliveries d ON e.id=d.event WHERE e.expires>? AND d.state='queued' AND d.next<=? LIMIT 16", (time.time(), time.time())).fetchall()
    for event_id, payload, number, tries in rows:
        # Reserve before I/O; a crash or ambiguous response must not resend.
        with connect() as db:
            claimed = db.execute("UPDATE deliveries SET state='submitting', next=?, tries=tries+1 WHERE event=? AND number=? AND state='queued' AND next<=?", (time.time()+min(900,30*2**min(tries,5)), event_id, number, time.time())).rowcount
        if not claimed:
            continue
        try:
            state = 'sent' if sender(number, text_for(event_id, json.loads(payload))) else 'queued'
        except Exception:
            state = 'uncertain'
        with connect() as db:
            db.execute("UPDATE deliveries SET state=? WHERE event=? AND number=? AND state='submitting'", (state, event_id, number))
    with connect() as db:
        db.execute('DELETE FROM deliveries WHERE event IN (SELECT id FROM events WHERE expires<?)', (time.time(),))
        db.execute('DELETE FROM events WHERE expires<?', (time.time(),))

class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        if self.path != '/events':
            self.send_error(404); return
        if not hmac.compare_digest(self.headers.get('Authorization', ''), 'Bearer ' + TOKEN):
            self.send_error(401); return
        try:
            length = int(self.headers.get('Content-Length', '0'))
            if not 0 < length <= MAX_BODY:
                self.send_error(413); return
            self.connection.settimeout(10)
            body = self.rfile.read(length)
            if len(body) != length:
                raise ValueError('Incomplete request')
            result = accept(json.loads(body))
            encoded = json.dumps(result).encode()
            self.send_response(200)
            self.send_header('Content-Type', 'application/json')
            self.send_header('Content-Length', str(len(encoded)))
            self.end_headers(); self.wfile.write(encoded)
        except (ValueError, KeyError, TypeError, OverflowError):
            self.send_error(400)
    def log_message(self, fmt, *args):
        # Avoid payloads, contacts and location in access logs.
        pass

def main():
    os.umask(0o077)
    if len(TOKEN) < 24 or TOKEN.startswith('replace-with-'):
        raise SystemExit('Set PROFILE_API_TOKEN to a strong shared token of at least 24 characters.')
    cert, key = os.environ.get('PROFILE_TLS_CERT'), os.environ.get('PROFILE_TLS_KEY')
    if not cert or not key:
        raise SystemExit('Set PROFILE_TLS_CERT and PROFILE_TLS_KEY. Use a certificate trusted by the phones.')
    initialize()
    def worker():
        while True:
            process_once(); time.sleep(5)
    threading.Thread(target=worker, daemon=True).start()
    server = ThreadingHTTPServer((os.environ.get('PROFILE_BIND', '127.0.0.1'), int(os.environ.get('PROFILE_PORT', '8443'))), Handler)
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version = ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(cert, key)
    server.socket = tls.wrap_socket(server.socket, server_side=True)
    print('Profile gateway ready. No SMS provider is used unless its environment variables are configured.')
    server.serve_forever()

if __name__ == '__main__':
    main()
