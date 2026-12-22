import importlib.util
import pathlib
import tempfile
import unittest
import uuid
import time

path = pathlib.Path(__file__).resolve().parents[1] / 'gateway' / 'server.py'
spec = importlib.util.spec_from_file_location('gateway', path)
gateway = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gateway)

class GatewayTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        gateway.DB = str(pathlib.Path(self.tmp.name) / 'test.sqlite3')
        gateway.initialize()
        self.data = {'created': int(time.time()*1000), 'expires': int(time.time()*1000)+3600000, 'id': str(uuid.uuid4()), 'payload': {'demo': False, 'contacts': [{'number': '+38761123456'}]}}
    def tearDown(self):
        self.tmp.cleanup()
    def test_idempotent_relay_copies(self):
        for _ in range(3): self.assertEqual(gateway.accept(self.data)['status'], 'queued')
        calls=[]
        gateway.process_once(lambda number, body: calls.append(number) or True)
        gateway.process_once(lambda *args: self.fail('Must not resend acknowledged event'))
        self.assertEqual(calls, ['+38761123456'])
        self.assertEqual(gateway.accept(self.data)['status'], 'sent')
    def test_same_id_different_payload_rejected(self):
        gateway.accept(self.data)
        self.data['payload']['reason']='modified'
        with self.assertRaises(ValueError): gateway.accept(self.data)
    def test_no_short_emergency_sms(self):
        self.data['payload']['contacts'][0]['number']='122'
        with self.assertRaises(ValueError): gateway.accept(self.data)
    def test_regular_contact_with_emergency_contact(self):
        self.data['payload']['contacts']=[{'number':'061234567'},{'number':'122'}]
        gateway.accept(self.data)
        calls=[]
        gateway.process_once(lambda number, body: calls.append(number) or True)
        self.assertEqual(calls,['061234567'])
    def test_location_coordinates_in_message(self):
        self.data['payload']['location']={'lat':43.8563,'lon':18.4131,'time':12345,'accuracy':12}
        text=gateway.text_for(self.data['id'],self.data['payload'])
        self.assertIn('43.8563,18.4131',text)
    def test_demo_cannot_send(self):
        self.data['payload']['demo']=True
        with self.assertRaises(ValueError): gateway.accept(self.data)
    def test_failed_provider_retains_queue(self):
        gateway.accept(self.data)
        gateway.process_once(lambda *args: False)
        self.assertEqual(gateway.accept(self.data)['status'], 'queued')
    def test_uncertain_provider_outcome_is_not_repeated(self):
        gateway.accept(self.data)
        calls=[]
        def ambiguous(number, body):
            calls.append(number)
            raise TimeoutError('Provider may already have accepted the SMS')
        gateway.process_once(ambiguous)
        gateway.process_once(lambda *args:self.fail('Ambiguous submission must not be sent again'))
        self.assertEqual(len(calls),1)
        with gateway.connect() as db:
            self.assertEqual(db.execute('SELECT state FROM deliveries').fetchone()[0],'uncertain')
    def test_crash_after_provider_reservation_does_not_repeat(self):
        gateway.accept(self.data)
        with gateway.connect() as db: db.execute("UPDATE deliveries SET state='submitting'")
        gateway.process_once(lambda *args:self.fail('Do not replay a reserved provider submission'))
    def test_invalid_location(self):
        self.data['payload']['location']={'lat':100,'lon':18}
        with self.assertRaises(ValueError): gateway.accept(self.data)

if __name__=='__main__': unittest.main()
