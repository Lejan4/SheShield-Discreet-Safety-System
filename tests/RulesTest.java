import com.example.core.Rules;
public final class RulesTest {
 static void check(boolean v) { if (!v) throw new AssertionError(); }
 public static void main(String[] args) {
  check(Rules.sameDevice("AA:BB:CC:11:22:33", "aa-bb-cc-11-22-33"));
  check(!Rules.sameDevice("AA:BB:CC:11:22:33", "AA:BB:CC:11:22:34"));
  check(!Rules.sameDevice("AB Shutter 3", "AB Shutter 3"));
  check(!Rules.sameDevice("02:00:00:00:00:00", "02:00:00:00:00:00"));
  long now=1_800_000_000_000L;
  check(Rules.validEnvelope(now,now+Rules.TTL,8,now));
  check(!Rules.validEnvelope(now,now+Rules.TTL,9,now));
  check(!Rules.validEnvelope(now-100,now-1,1,now));
  check(!Rules.validEnvelope(now,now+Rules.TTL+1,0,now));
  check(!Rules.validEnvelope(now+180000,now+200000,0,now));
  check(!Rules.ordinaryNumber("122"));check(Rules.ordinaryNumber("+38761123456"));
  check(Rules.contactInput("061234567").equals("061234567"));
  check(Rules.contactInput("122").equals("122"));
  for(String invalid : new String[]{"06123456","0612345678","+38761123456","12","1222","061 234 567"}) {
   boolean rejected=false;try{Rules.contactInput(invalid);}catch(IllegalArgumentException e){rejected=true;}check(rejected);
  }
  check(Rules.smsDestination("061234567").equals("+38761234567"));
  check(Rules.localDisplay("+38761234567").equals("061234567"));
  check(Rules.localDisplay("0038761234567").equals("061234567"));
  Rules.Shake shake=new Rules.Shake();
  check(!shake.sample(2.5,100));check(!shake.sample(3.5,400));
  shake.sample(1,450);check(shake.sample(2.6,600));
  shake.sample(1,700);check(!shake.sample(3.2,950));
  Rules.Shake walking=new Rules.Shake();for(int i=0;i<100;i++)check(!walking.sample(1.6,i*100));
  Rules.Shake separated=new Rules.Shake();check(!separated.sample(2.5,0));separated.sample(1,100);check(!separated.sample(2.5,3000));
  Rules.Shake restartedMotion=new Rules.Shake();
  check(!restartedMotion.sample(Double.NaN,100));check(!restartedMotion.sample(Double.POSITIVE_INFINITY,200));
  check(!restartedMotion.sample(2.8,50000));
  restartedMotion.reset();
  check(!restartedMotion.sample(2.8,51000));
  check(!restartedMotion.sample(1,51100));check(restartedMotion.sample(2.8,51500));
  // Same event times are used when the screen is locked; no Activity state is needed.
  Rules.Shake locked=new Rules.Shake();
  check(!locked.sample(1,36000000));check(!locked.sample(2.6,36000200));
  check(!locked.sample(1,36000300));check(locked.sample(2.7,36000700));
  Rules.Presence presence=new Rules.Presence();
  check(presence.appeared("a",now));check(!presence.appeared("a",now+10000));
  check(!presence.appeared("a",now+100000));check(!presence.appeared("a",now+230000));
  for(int minute=1;minute<=360;minute++)check(!presence.appeared("a",now+minute*60000L));
  Rules.Presence restarted=new Rules.Presence();restarted.restore("a",true);check(!restarted.appeared("a",now+1000000));
  presence.disconnected("a");check(presence.appeared("a",now+1000001));check(!presence.appeared("a",now+1000002));
  check(Rules.activationRemainingSeconds(0,now)==0);
  check(Rules.activationRemainingSeconds(now,now+119000)==1);
  check(Rules.activationRemainingSeconds(now,now+120000)==0);
  check(Rules.activationRemainingSeconds(now,now)==120);
  check(Rules.retryDelay(100)<=120000);
  for(String state:new String[]{"submitting","submitted","sending","sent","delivered","uncertain","partial","failed_final","failed"}) {
   for(int minute=0;minute<=360;minute++)check(!Rules.canSubmitSms(state,0,now+minute*60000L));
  }
  check(Rules.canSubmitSms("",0,now));check(Rules.canSubmitSms("permission_required",0,now));
  check(!Rules.canSubmitSms("retryable",now+120000,now));check(Rules.canSubmitSms("retryable",now+120000,now+120000));
  check(Rules.safeRadioFailure(2));check(Rules.safeRadioFailure(4));check(!Rules.safeRadioFailure(1));
  check(Rules.afterSentParts(2,1,new int[]{4}).equals("partial"));
  check(Rules.afterSentParts(2,0,new int[]{4}).equals("submitted"));
  check(Rules.afterSentParts(2,0,new int[]{4,2}).equals("retryable"));
  check(Rules.afterSentParts(2,0,new int[]{4,1}).equals("failed_final"));
  check(Rules.afterSentParts(2,2,new int[]{}).equals("sent"));
  Rules.Presence idle=new Rules.Presence();int submissions=0;String sms="";
  for(int minute=0;minute<=10;minute++) {
   if(idle.appeared("remote",now+minute*60000L)) {sms="";if(Rules.canSubmitSms(sms,0,now)){submissions++;sms="submitted";}}
   if(Rules.canSubmitSms(sms,0,now+minute*60000L))submissions++;
  }
  check(submissions==1);
  idle.disconnected("remote");check(idle.appeared("remote",now+660000));

  System.out.println("Rules: MAC isolation, expiry, hop limits, 3/9-digit input, international conversion, double shake peaks, 120s minimum, persistent presence latch and no timer resubmission passed.");
 }
}
