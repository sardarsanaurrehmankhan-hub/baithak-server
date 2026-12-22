package pk.baithak;
import java.util.*;

/** Original multi-side variants. Canonical coordinates never depend on the viewer. */
final class ArenaGame {
 static final int SIZE=14,N=SIZE*SIZE;
 static final int PAWN=1,KNIGHT=2,BISHOP=3,ROOK=4,QUEEN=5,KING=6,MAN=7,CROWN=8;
 static final int[][] DIAG={{1,1},{1,-1},{-1,1},{-1,-1}},ORTH={{1,0},{-1,0},{0,1},{0,-1}},KNIGHTS={{1,2},{1,-2},{-1,2},{-1,-2},{2,1},{2,-1},{-2,1},{-2,-1}};
 final int mode;final boolean chess,team;final int[] seats,board=new int[N];final boolean[] alive=new boolean[4];int turn,winner=-1,chain=-1,quiet;
 static final class Move {
  final int from,to,taken;Move(int f,int t,int c){from=f;to=t;taken=c;}
  String wire(){return "A "+from+" "+to;}
 }
 ArenaGame(int mode){
  if(!OnlineWire.arena(mode))throw new IllegalArgumentException("Arena mode");
  this.mode=mode;chess=OnlineWire.arenaChess(mode);team=OnlineWire.team(mode);seats=OnlineWire.seats(mode);turn=seats[0];
  for(int s:seats){alive[s]=true;for(int x=3;x<11;x++){
   if(chess){int[] back={ROOK,KNIGHT,BISHOP,QUEEN,KING,BISHOP,KNIGHT,ROOK};board[world(x,13,s)]=piece(s,back[x-3]);board[world(x,12,s)]=piece(s,PAWN);}
   else for(int y=12;y<=13;y++){int sq=world(x,y,s);if(((sq%SIZE+sq/SIZE)&1)==1)board[sq]=piece(s,MAN);}
  }}
 }
 static int piece(int s,int type){return 1+s*8+type-1;}
 static int owner(int p){return (p-1)/8;}
 static int type(int p){return (p-1)%8+1;}
 static boolean valid(int x,int y){return x>=0&&x<SIZE&&y>=0&&y<SIZE&&(x>=3&&x<11||y>=3&&y<11);}
 static boolean valid(int a){return a>=0&&a<N&&valid(a%SIZE,a/SIZE);}
 static int world(int x,int y,int s){switch(s){case 1:return x*SIZE+SIZE-1-y;case 2:return (SIZE-1-y)*SIZE+SIZE-1-x;case 3:return (SIZE-1-x)*SIZE+y;default:return y*SIZE+x;}}
 // Match the directions of the canonical seat orientation used by the game.
 static int view(int a,int s){int x=a%SIZE,y=a/SIZE;switch(s){case 1:return (SIZE-1-x)*SIZE+y;case 2:return (SIZE-1-y)*SIZE+SIZE-1-x;case 3:return x*SIZE+SIZE-1-y;default:return a;}}
 static int inverse(int a,int s){return world(a%SIZE,a/SIZE,s);}
 boolean friendly(int a,int b){return OnlineWire.allied(mode,a,b);}
 int relative(int pos,int dx,int dy){int x=pos%SIZE+dx,y=pos/SIZE+dy;return valid(x,y)?y*SIZE+x:-1;}
 boolean enemy(int a,int seat){return a>=0&&board[a]!=0&&!friendly(owner(board[a]),seat);}
 void checkMoves(int from,boolean captures,List<Move> out){
  int p=board[from],s=owner(p);int local=view(from,s);int y=local/SIZE,x=local%SIZE;
  for(int[] d:DIAG){
   if(!captures&&type(p)==MAN&&d[1]!=-1)continue; // men may capture in either direction
   int nx=x+d[0],ny=y+d[1];if(!valid(nx,ny))continue;int middle=world(nx,ny,s);
   if(!captures){if(board[middle]==0)out.add(new Move(from,middle,-1));}
   else if(enemy(middle,s)&&valid(nx+d[0],ny+d[1])){int to=world(nx+d[0],ny+d[1],s);if(board[to]==0)out.add(new Move(from,to,middle));}
  }
 }
 void chessMoves(int from,List<Move> out){
  int p=board[from],s=owner(p),t=type(p);
  if(t==PAWN){int a=view(from,s),x=a%SIZE,y=a/SIZE;
   if(valid(x,y-1)){int to=world(x,y-1,s);if(board[to]==0){out.add(new Move(from,to,-1));if(y==12&&valid(x,y-2)){int second=world(x,y-2,s);if(board[second]==0)out.add(new Move(from,second,-1));}}}
   for(int dx:new int[]{-1,1})if(valid(x+dx,y-1)){int to=world(x+dx,y-1,s);if(enemy(to,s))out.add(new Move(from,to,to));}return;
  }
  if(t==KNIGHT){for(int[] d:KNIGHTS)slide(from,s,d,1,out);return;}
  if(t==ROOK||t==QUEEN||t==KING)for(int[] d:ORTH)slide(from,s,d,t==KING?1:SIZE,out);
  if(t==BISHOP||t==QUEEN||t==KING)for(int[] d:DIAG)slide(from,s,d,t==KING?1:SIZE,out);
 }
 void slide(int from,int s,int[] d,int length,List<Move> out){for(int k=1;k<=length;k++){int to=relative(from,d[0]*k,d[1]*k);if(to<0)break;if(board[to]==0)out.add(new Move(from,to,-1));else{if(enemy(to,s))out.add(new Move(from,to,to));break;}}}
 List<Move> moves(int s){
  ArrayList<Move> out=new ArrayList<>();if(winner!=-1||!alive[s])return out;
  if(!chess){if(chain>=0&&s==turn){checkMoves(chain,true,out);return out;}for(int i=0;i<N;i++)if(board[i]!=0&&owner(board[i])==s)checkMoves(i,true,out);if(!out.isEmpty())return out;}
  for(int i=0;i<N;i++)if(board[i]!=0&&owner(board[i])==s){if(chess)chessMoves(i,out);else checkMoves(i,false,out);}return out;
 }
 boolean done(){return winner!=-1;}
 void eliminate(int s){alive[s]=false;for(int i=0;i<N;i++)if(board[i]!=0&&owner(board[i])==s)board[i]=0;}
 void result(){int a=-1;for(int s:seats)if(alive[s]){if(a<0)a=s;else if(!friendly(a,s))return;}winner=a<0?-2:a;}
 int next(int s){for(int i=0;i<seats.length;i++)if(seats[i]==s)return seats[(i+1)%seats.length];return seats[0];}
 boolean play(int actor,String cmd){
  if(done()||actor!=turn)return false;Move selected=null;for(Move m:moves(turn))if(m.wire().equals(cmd)){selected=m;break;}if(selected==null)return false;
  int p=board[selected.from],taken=selected.taken<0?0:board[selected.taken];
  board[selected.from]=0;if(selected.taken>=0)board[selected.taken]=0;board[selected.to]=p;
  if(taken!=0){quiet=0;int enemy=owner(taken);if(chess&&type(taken)==KING)eliminate(enemy);else if(!chess){boolean any=false;for(int v:board)if(v!=0&&owner(v)==enemy)any=true;if(!any)eliminate(enemy);}}else quiet++;
  if(view(selected.to,actor)/SIZE==0){if(chess&&type(p)==PAWN){board[selected.to]=piece(actor,QUEEN);quiet=0;}else if(!chess&&type(p)==MAN)board[selected.to]=piece(actor,CROWN);}
  result();if(done())return true;
  if(!chess&&taken!=0){chain=selected.to;if(!moves(actor).isEmpty())return true;}
  chain=-1;if(quiet>=160){winner=-2;return true;}
  for(int i=0;i<seats.length;i++){turn=next(turn);if(!alive[turn])continue;if(!moves(turn).isEmpty())return true;eliminate(turn);result();if(done())return true;}
  winner=-2;return true;
 }
}
