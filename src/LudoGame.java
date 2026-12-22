package pk.baithak;
import java.util.*;
/** Deterministic core: gold human then green, blue and red. -1 is yard, 56 home. */
final class LudoGame {
 static final int FINISH=56;
 static final int[] START={39,0,13,26};
 static final int[][] TRACK={
 {1,6},{2,6},{3,6},{4,6},{5,6},{6,5},{6,4},{6,3},{6,2},{6,1},{6,0},{7,0},{8,0},
 {8,1},{8,2},{8,3},{8,4},{8,5},{9,6},{10,6},{11,6},{12,6},{13,6},{14,6},{14,7},{14,8},
 {13,8},{12,8},{11,8},{10,8},{9,8},{8,9},{8,10},{8,11},{8,12},{8,13},{8,14},{7,14},{6,14},
 {6,13},{6,12},{6,11},{6,10},{6,9},{5,8},{4,8},{3,8},{2,8},{1,8},{0,8},{0,7},{0,6}};
 final int[][] pieces=new int[4][4];
 final int bots;final boolean quick,team;final int goal;
 final boolean[] active;
 int turn=0, die=0, sixes=0, winner=-1;
 boolean forfeited=false,rollDue=true;
 // Saved dice belong to the current turn. Six grants its extra roll immediately, not when spent.
 final ArrayList<Integer> bank=new ArrayList<>();
 static final class Action {final int value,piece;Action(int d,int i){value=d;piece=i;}}

 LudoGame(){this(3);}
 LudoGame(int bots){this(bots,false);}
 LudoGame(int bots,boolean quick){this(bots,quick,false);}
 LudoGame(int bots,boolean quick,boolean team){
  if(bots<1||bots>3)throw new IllegalArgumentException("Choose one or three bots");
  this.bots=bots;this.quick=quick;this.team=team&&bots==3;goal=quick?2:4;active=new boolean[]{true,bots==3,true,bots>=2};
  for(int[] a:pieces)Arrays.fill(a,-1);
  if(quick)for(int i=0;i<4;i++)if(active(i))pieces[i][0]=0;
 }
 boolean allied(int a,int b){return a==b||team&&((a-b)&1)==0;}
 boolean won(int seat){return winner>=0&&allied(winner,seat);}
 boolean active(int player){return player>=0&&player<4&&active[player];}
 int activeMask(){return bots==1?5:bots==2?13:15;}
 static int track(int player,int progress){return progress<0||progress>50?-1:(START[player]+progress)%52;}
 static boolean safe(int square){if(square<0)return false;for(int start:START)if(square==start||square==(start+8)%52)return true;return false;}
 static float gx(int player,int piece,int progress){
  if(progress<0){int left=(player==2||player==3)?9:0;return left+(piece%2==0?1.75f:4.25f);}
  if(progress<=50)return TRACK[track(player,progress)][0]+.5f;
  int k=progress-50;
  switch(player){case 0:return 7.5f;case 1:return k+.5f;case 2:return 7.5f;default:return 14.5f-k;}
 }
 static float gy(int player,int piece,int progress){
  if(progress<0){int top=(player==0||player==3)?9:0;return top+(piece/2==0?1.75f:4.25f);}
  if(progress<=50)return TRACK[track(player,progress)][1]+.5f;
  int k=progress-50;
  switch(player){case 0:return 14.5f-k;case 1:return 7.5f;case 2:return k+.5f;default:return 7.5f;}
 }
 int finished(int player){int n=0;for(int p:pieces[player])if(p==FINISH)n++;return n;}
 boolean canRoll(){return rollDue&&winner<0;}
 void roll(int number){
  if(!active(turn)||!canRoll()||number<1||number>6)throw new IllegalStateException("Roll unavailable");
  forfeited=false;
  if(number==6)sixes++;else sixes=0;
  if(sixes>=3){forfeited=true;bank.clear();rollDue=false;sixes=0;} // three consecutive sixes: entire bank forfeited
  else {bank.add(number);rollDue=number==6;}
  syncSelection();
 }
 int target(int progress){return target(progress,die);}
 int target(int progress,int value){return progress<0?0:progress+value;}
 boolean enemyBlock(int player,int square){
  if(square<0||safe(square))return false;
  for(int p=0;p<4;p++)if(!allied(p,player)&&active(p)){int count=0;for(int q:pieces[p])if(track(p,q)==square)count++;if(count>=2)return true;}
  return false;
 }
 boolean canMove(int i,int value){
  if(!active(turn)||winner>=0||rollDue||!bank.contains(value)||i<0||i>=4)return false;int progress=pieces[turn][i];
  if(progress<0)return value==6;
  if(progress>=FINISH||progress+value>FINISH)return false;
  for(int j=progress+1;j<=Math.min(50,progress+value);j++)if(enemyBlock(turn,track(turn,j)))return false;
  return true;
 }
 boolean canMove(int i){return die>0&&canMove(i,die);}
 ArrayList<Integer> legalValues(){
  ArrayList<Integer> a=new ArrayList<>();
  if(rollDue||winner>=0)return a;
  for(int d:bank)if(!a.contains(d)){for(int i=0;i<4;i++)if(canMove(i,d)){a.add(d);break;}}
  return a;
 }
 ArrayList<Action> actions(){
  ArrayList<Action> a=new ArrayList<>();for(int d:legalValues())for(int i=0;i<4;i++)if(canMove(i,d))a.add(new Action(d,i));return a;
 }
 boolean selectDie(int value){if(!legalValues().contains(value))return false;die=value;return true;}
 void syncSelection(){die=0;ArrayList<Integer> d=legalValues();if(d.size()==1)die=d.get(0);}
 ArrayList<Integer> legal(){ArrayList<Integer> r=new ArrayList<>();for(int i=0;i<4;i++)if(canMove(i))r.add(i);return r;}
 /** One meaningful outcome (yard or stacked pawns equivalent) across the selected die. */
 int automaticMove(){ArrayList<Integer> a=legal();if(a.isEmpty())return -1;int first=a.get(0),from=pieces[turn][first];for(int i:a)if(pieces[turn][i]!=from)return -1;return first;}
 int capturesAt(int player,int progress){
  int t=track(player,progress);if(t<0||safe(t))return 0;int n=0;
  for(int p=0;p<4;p++)if(!allied(p,player)&&active(p))for(int v:pieces[p])if(track(p,v)==t)n++;
  return n;
 }
 static class Move {
  final int player,piece,from,to,roll,captured;
  final int[] victims;
  final boolean extra,finished;
  Move(int p,int i,int f,int t,int d,int c,int[] v,boolean extra){player=p;piece=i;from=f;to=t;roll=d;captured=c;victims=v;this.extra=extra;finished=t==FINISH;}
 }
 Move move(int index){
  if(!canMove(index))throw new IllegalArgumentException("Illegal move");
  int p=turn,from=pieces[p][index],to=target(from),d=die;
  pieces[p][index]=to;int t=track(p,to),n=0;int[] victims=new int[12];
  if(t>=0&&!safe(t))for(int other=0;other<4;other++)if(!allied(other,p)&&active(other))for(int i=0;i<4;i++)if(track(other,pieces[other][i])==t){
   victims[n++]=other*4+i;pieces[other][i]=-1;
  }
  if(finished(p)>=goal&&(!team||finished((p+2)%4)>=goal))winner=p;
  bank.remove(Integer.valueOf(d));
  boolean extra=winner<0&&(n>0||to==FINISH);
  forfeited=false;
  if(winner>=0){bank.clear();die=0;rollDue=false;}
  else if(team&&finished(p)>=goal)finishTurn();
  else if(extra){rollDue=true;die=0;} // capture/home bonus must be rolled before spending any remaining dice
  else if(bank.isEmpty())finishTurn();
  else {rollDue=false;syncSelection();}
  return new Move(p,index,from,to,d,n,Arrays.copyOf(victims,n),extra);
 }
 void pass(){
  if(rollDue||winner>=0||!actions().isEmpty())throw new IllegalStateException("Pass unavailable");
  finishTurn();
 }
 void finishTurn(){bank.clear();die=0;forfeited=false;rollDue=true;do{turn=(turn+3)%4;}while(!active(turn)||team&&finished(turn)>=goal);sixes=0;}
 Action chooseAction(Random rng){
  ArrayList<Action> options=actions();if(options.isEmpty())return null;
  Action best=options.get(0);float high=-Float.MAX_VALUE;
  for(Action action:options){
   int i=action.piece,value=action.value,f=pieces[turn][i],t=target(f,value),sq=track(turn,t);float score=t*.55f+rng.nextFloat()*5;
   if(f<0)score+=29;if(t==FINISH)score+=125;if(t>=51)score+=31;
   score+=capturesAt(turn,t)*95;if(safe(sq))score+=20;
   if(f>=0&&safe(track(turn,f))&&!safe(sq))score-=6;
   if(sq>=0&&!safe(sq)){
    for(int p=0;p<4;p++)if(!allied(p,turn)&&active(p))for(int v:pieces[p]){int o=track(p,v);if(o<0)continue;int distance=(sq-o+52)%52;if(distance>=1&&distance<=6&&v+distance<=50)score-=8;}
    for(int j=0;j<4;j++)if(j!=i&&track(turn,pieces[turn][j])==sq)score+=14;
   }
   if(score>high){high=score;best=action;}
  }return best;
 }
 int choose(Random rng){Action a=chooseAction(rng);if(a==null)return -1;selectDie(a.value);return a.piece;}
}
