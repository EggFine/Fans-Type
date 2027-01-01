// Types on the compiled dictionary. Usage: session_test <shared directory> <empty user directory>
#include <algorithm>
#include <atomic>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <memory>
#include <regex>
#include <thread>
#include <tuple>
#include <vector>

#include "dates.h"
#include "session.h"

namespace {
std::vector<std::string> Split(const std::string& text) {
  std::vector<std::string> parts;
  for (size_t start = 0, end; (end = text.find('\0', start)) != std::string::npos; start = end + 1)
    parts.push_back(text.substr(start, end - start));
  return parts;
}

void Expect(const std::string& what, const std::string& actual, const std::string& expected) {
  std::cout << (actual == expected ? "ok   " : "FAIL ") << what << ": " << actual << std::endl;
  if (actual == expected) return;
  std::cout << "     expected: " << expected << std::endl;
  std::exit(1);
}

std::vector<std::string> Type(Session& session, const std::string& keys) {
  for (char key : keys) session.Process(key);
  return Split(session.Output(20));
}

constexpr int kReturn = 0xff0d, kBackSpace = 0xff08;

void Open(std::unique_ptr<Session>& session, const char* shared_dir, const char* user_dir, const char* schema) {
  session.reset();
  session.reset(Session::Open(shared_dir, user_dir, schema, 0));
  if (!session) Expect(schema, "does not start", "starts");
}

// The first candidate for these keys
std::string First(Session& session, const std::string& keys) {
  const auto out = Type(session, keys);
  session.Clear();
  return out.size() > 2 ? out.at(2) : "";
}

std::string Commit(Session& session, const std::string& keys) {
  std::string all;
  for (char key : keys) {
    session.Process(key);
    all += Split(session.Output(0)).at(0);
  }
  session.Clear();
  return all;
}

// Those of the next keys that would end the word
std::string Ending(Session& session, const std::string& keys, const std::string& next) {
  Type(session, keys);
  std::string all;
  for (char key : next) {
    if (session.Ends(key)) all += key;
  }
  session.Clear();
  return all;
}

void TestStrokes(const char* shared_dir, const char* user_dir, std::unique_ptr<Session>& session) {
  Open(session, shared_dir, user_dir, "fanstype_stroke");
  const auto first = [&](const std::string& keys) { return First(*session, keys); };
  Expect("strokes: whole characters", first("h") + first("pn") + first("hs") + first("szhh") + first("pshzn"), "一人十日代");
  Expect("common ones before the last stroke", first("pszhhpz") + first("phzhz") + first("szhhhshp") + first("nhpnn"), "的我是这");
  Expect("any stroke", first("xszhhpzn") + first("pxzhx"), "的白");
  auto out = Type(*session, "xx");
  Expect("any two", out.at(1) + out.at(2), "xx人");
  session->Process(kBackSpace);
  out = Split(session->Output(3));
  Expect("Backspace", out.at(1) + out.at(2), "x一");
  session->Process(kBackSpace);
  Expect("until nothing is left", Split(session->Output(3)).at(1), "");
  Expect("no such character", std::to_string(Type(*session, "hszzzzzzzzzzzzzz").size()), "2");
  session->Clear();
  Expect("Space", Commit(*session, "hs "), "十");
  Expect("a comma", Commit(*session, "hs,"), "十，");
  Expect("what ends a character", Ending(*session, "hs", "hx,'"), ",'");
  Expect("a traditional one as it is written", first("npzzznnnn"), "為");
  session->SetTraditional(true);
  Expect("and for the simplified one", first("npzn"), "為");
  session->SetTraditional(false);
  Type(*session, "pnx");
  session->Select(2);
  Split(session->Output(0));
  session->Flush();
  Type(*session, "pnx");
  Expect("nothing is learned or can be fixed", session->IsLearned(0) || session->IsLearned(2) ? "learned" : session->PinAt(0), "");
  session->Clear();
  const auto phrases = std::filesystem::path(user_dir) / "custom_phrase.txt";
  std::ofstream(phrases) << "# no comment\nme@example.com\ths\t2\n发票抬头\thspnzhspnz\t1\n";
  Open(session, shared_dir, user_dir, "fanstype_stroke");
  out = Type(*session, "hs");
  Expect("a phrase comes first, and the character behind it", out.at(1) + out.at(2) + out.at(3), "hsme@example.com十");
  session->Clear();
  Expect("where there is no character", Commit(*session, "hspnzhspnz "), "发票抬头");
  Expect("not for more strokes", first("hsh"), "工");
  session->SetTraditional(true);
  Expect("as it is written", first("hspnzhspnz") + first("npzn"), "发票抬头為");
  session->SetTraditional(false);
  std::filesystem::remove(phrases);
}

void TestWubi(const char* shared_dir, const char* user_dir, std::unique_ptr<Session>& session) {
  const auto phrases = std::filesystem::path(user_dir) / "custom_phrase.txt";
  std::ofstream(phrases) << "# no comment\nme@example.com\tem\t3\na@b.c\temail\t2\n王\tgg\t1\n";
  Open(session, shared_dir, user_dir, "fanstype_wubi");
  const auto first = [&](const std::string& keys) { return First(*session, keys); };
  Expect("Wubi: one letter", first("g") + first("q") + first("r") + first("y") + first("j"), "一我的主是");
  Expect("characters", first("wq") + first("wqiy") + first("khk") + first("vb"), "你你中好");
  Expect("words", first("wqvb") + first("khlg") + first("aaaa"), "你好中国工");
  Expect("the fourth letter commits the only one", Commit(*session, "dmyh"), "布店");
  Expect("but not one of several", Commit(*session, "wqvb"), "");
  Expect("the fifth does", Commit(*session, "wqvbg"), "你好");
  auto out = Type(*session, "wqvb");
  session->Process(kBackSpace);
  Expect("Backspace", Split(session->Output(3)).at(1), "wqv");
  session->Process(kReturn);
  Expect("Enter commits the letters", Split(session->Output(0)).at(0), "wqv");
  Expect("a comma", Commit(*session, "wq,"), "你，");
  Expect("by Pinyin", first("zni") + first("zzhong") + first("zlv"), "你中绿");
  Expect("a phrase", first("em"), "me@example.com");
  Expect("the letters of a longer one commit nothing", Commit(*session, "email"), "");
  Expect("and it comes first", first("email"), "a@b.c");
  Expect("another letter ends it", Commit(*session, "emailg") + Commit(*session, "email "), "a@b.ca@b.c");
  Expect("letters that only begin like it", Commit(*session, "emaig") + Commit(*session, "emai "), "股东股东");
  Expect("what ends three letters", Ending(*session, "wqv", "bG,;1"), "G,;1");
  Expect("four", Ending(*session, "wqvb", "gG,'"), "gG,'");
  Expect("the beginning of the longer one", Ending(*session, "emai", "lg"), "g");
  Expect("and Pinyin", Ending(*session, "zzhong", "g,"), ",");
  Expect("so does a capital", Commit(*session, "wqvbG"), "你好");
  out = Type(*session, "tgemwq");
  Expect("no such code", out.at(0) + out.at(1), "tgemwq");
  session->Clear();
  Expect("Pinyin is longer", Commit(*session, "zzhong") + Commit(*session, "zshuang "), "双");
  session->SetTraditional(true);
  Expect("traditional", first("khlg"), "中國");
  session->SetTraditional(false);
  out = Type(*session, "wqvb");
  session->Select(1);
  Split(session->Output(0));
  session->Flush();
  Expect("the order never changes", first("wqvb"), out.at(2));
  Type(*session, "wqvb");
  const auto pin = Split(session->PinAt(1));
  session->Clear();
  Expect("a word to fix", pin.at(0) + " " + pin.at(1), "wqvb " + out.at(3));
  session->SetPins(pin);
  Expect("comes first", first("wqvb"), out.at(3));
  session->SetPins({});
  std::filesystem::remove(phrases);
}

void TestZhuyin(const char* shared_dir, const char* user_dir, std::unique_ptr<Session>& session) {
  Open(session, shared_dir, user_dir, "fanstype");
  Type(*session, "shishi");
  session->Select(4);
  Split(session->Output(0));
  session->Flush();
  const auto learned = First(*session, "shishi");
  Open(session, shared_dir, user_dir, "fanstype_zhuyin");
  const auto first = [&](const std::string& keys) { return First(*session, keys); };
  auto out = Type(*session, "nihO");
  Expect("Zhuyin", out.at(1) + " " + out.at(2), "ㄋㄧ ㄏㄠ 你好");
  session->Clear();
  out = Type(*session, "ni3hO3");
  Expect("with tones", out.at(1) + " " + out.at(2), "ㄋㄧˇㄏㄠˇ 你好");
  session->Process('4');
  Expect("another tone", Split(session->Output(1)).at(1), "ㄋㄧˇㄏㄠˋ");
  session->Process(kBackSpace);
  Expect("Backspace", Split(session->Output(1)).at(1), "ㄋㄧˇㄏㄠ");
  session->Clear();
  out = Type(*session, "ni3hO3");
  session->Select(static_cast<int>(std::find(out.begin() + 2, out.end(), "你") - out.begin()) - 2);
  session->Process('4');
  out = Split(session->Output(1));
  Expect("also behind a choice", out.at(1) + " " + out.at(2), "你ㄏㄠˋ 好");
  session->Clear();
  Expect("all kinds of them", first("ZuG") + first("lv") + first("vG") + first("xvE") + first("guK") + first("R") + first("iE") + first("uo") + first("S"), "中绿用学光而也我是");
  Expect("a sentence", first("jiNtiMtiMqiZNbucuo"), "今天天气真不错");
  Expect("with tones", first("jiNtiMtiMqi4ZNbu2cuo4"), "今天天气真不错");
  Expect("the first signs", first("Sj"), "时间");
  Expect("what ends a word", Ending(*session, "nihO", "b,'"), ",");
  Expect("a comma", Commit(*session, "nihO,"), "你好，");
  SetTime(1798650300);
  out = Type(*session, "Sj");
  session->Clear();
  Expect("the time", out.at(3) + "|" + Type(*session, "rq").at(3), "01:05|2026年12月31日");
  session->Clear();
  session->SetTraditional(true);
  Expect("traditional", first("tU2fa3"), "頭髮");
  session->SetTraditional(false);
  Expect("what was learned in Pinyin", first("SS"), learned);
  // Private, and then not
  out = Type(*session, "SSS");
  session->SetPrivate(true);
  session->Select(1);
  Split(session->Output(0));
  session->Flush();
  Expect("private", first("SSS"), out.at(2));
  session->SetPrivate(false);
  Type(*session, "SSS");
  session->Select(1);
  Split(session->Output(0));
  session->Flush();
  Expect("learned", first("SSS"), out.at(3));
  Type(*session, "nihO");
  const auto pin = Split(session->PinAt(2));
  session->Clear();
  Expect("a word to fix, in Pinyin", pin.at(0) + " " + pin.at(1), "ni hao 拟好");
  session->SetPins(pin);
  Expect("comes first", first("nihO") + first("ni3hO3"), "拟好拟好");
  session.reset();
  session.reset(Session::Open(shared_dir, user_dir, "fanstype_zhuyin", 1));
  Expect("fuzzy sounds", First(*session, "zuGguo"), "中国");
  Open(session, shared_dir, user_dir, "fanstype");
  session->SetPins(pin);
  Expect("also in Pinyin", first("nihao"), "拟好");
  session->SetPins({});
  // By the signs for the letters, as Phrase.kt writes them
  const auto phrases = std::filesystem::path(user_dir) / "custom_phrase.txt";
  std::ofstream(phrases) << "# no comment\nme@example.com\tix\t2\n13800000000\tSj\t1\n";
  Open(session, shared_dir, user_dir, "fanstype_zhuyin");
  out = Type(*session, "ix");
  Expect("a phrase", out.at(1) + " " + out.at(2) + " " + (session->IsLearned(0) ? "learned" : "") + session->PinAt(0), "ix me@example.com ");
  session->Clear();
  out = Type(*session, "Sj");
  Expect("in front of the words and the time", out.at(2) + " " + out.at(3), "13800000000 时间");
  session->Clear();
  Expect("chosen", Commit(*session, "ix "), "me@example.com");
  std::ofstream(phrases) << "# no comment\nphrase\tS\t1\nphrase\tuo\t1\n";
  Open(session, shared_dir, user_dir, "fanstype_zhuyin");
  Expect("not with a tone", First(*session, "S") + First(*session, "S4") + First(*session, "uo") + First(*session, "uo3"), "phrase是phrase我");
  Expect("there are no letters for such words", First(*session, "Txu"), "下午");
  std::filesystem::remove(phrases);
}

// Whatever else the letters are: a syllable, the first letters of a word, or a word in English
void TestShortcuts(const char* shared_dir, const char* user_dir, std::unique_ptr<Session>& session) {
  const auto phrases = std::filesystem::path(user_dir) / "custom_phrase.txt";
  const std::string letters = "abcdefghijklmnopqrstuvwxyz";
  for (const auto& [schema, keys] : {std::pair<const char*, std::string>{"fanstype", letters}, {"fanstype_flypy", letters},
                                     {"fanstype_wubi", letters.substr(0, 25)}, {"fanstype_zhuyin", "bdgjqZSzsiuvaAK"}}) {
    std::ofstream file(phrases);
    file << "# no comment\n";
    for (char a : keys) {
      for (char b : keys) file << "phrase\t" << a << b << "\t1\n";
    }
    file.close();
    Open(session, shared_dir, user_dir, schema);
    std::string not_first;
    for (char a : keys) {
      for (char b : keys) {
        if (First(*session, {a, b}) != "phrase") not_first += std::string(" ") + a + b;
      }
    }
    Expect(std::string("shortcuts of two letters that are not first, ") + schema, not_first, "");
  }
  // On nine keys hd and dh are also those of 个 and 地, which stay first. On fourteen it is ge that has the keys of 个.
  for (const auto& [schema, character, word] : {std::tuple<const char*, std::string, std::string>{"fanstype_nine", "GD", "DW"}, {"fanstype_fourteen", "GE", "EZ"}}) {
    std::ofstream(phrases) << "# no comment\none\t" << character << "\t3\ntwo\t" << character << "\t2\none\t" << word << "\t1\none\tG\t1\nphrase\two\t1\n";
    Open(session, shared_dir, user_dir, schema);
    const auto out = Type(*session, character);
    session->Clear();
    Expect(std::string("behind a usual character, ") + schema, out.at(2) + out.at(3) + out.at(4) + First(*session, character + "'"), "个onetwo个");
    Expect("but in front of a word, for a single key, and with letters", First(*session, word) + First(*session, "G") + First(*session, "wo"), "oneonephrase");
  }
  std::filesystem::remove(phrases);
}

// Letters and characters in one word, see mixed.cc
void TestMixed(const char* shared_dir, const char* user_dir, std::unique_ptr<Session>& session) {
  const auto place = [&](const std::string& keys, const std::string& word) {
    const auto out = Type(*session, keys);
    session->Clear();
    const auto found = std::find(out.begin() + 2, out.end(), word);
    return found == out.end() ? "-" : std::to_string(found - out.begin() - 1);  // from 1 on
  };
  Open(session, shared_dir, user_dir, "fanstype");
  Expect("with capitals", First(*session, "Txu") + First(*session, "QQhao") + First(*session, "kalaOK") + First(*session, "T'xu"), "T恤QQ号卡拉OKT恤");
  Expect("without", place("txu", "T恤") + place("kge", "K歌") + place("bzhan", "B站"), "222");
  Expect("in a sentence", First(*session, "wochuanTxu") + First(*session, "woyaochangKge"), "我穿T恤我要唱K歌");
  Expect("the letters apart from the Pinyin", Type(*session, "QQyinyue").at(1), "QQ yin yue");
  session->Clear();
  Expect("nothing for half of it", place("tx", "T恤") + place("txus", "T恤"), "--");
  Expect("but by the first letters, as other words", First(*session, "Kg") + First(*session, "Bb"), "K歌B班");
  Expect("behind a word in English", First(*session, "Am") + place("Am", "A面") + First(*session, "Up") + place("Tx", "T恤"), "am2up2");
  session->SetTraditional(true);
  Expect("traditional", First(*session, "QQhao"), "QQ號");
  session->SetTraditional(false);
  Type(*session, "Txu");
  Expect("nothing to forget or to fix", (session->IsLearned(0) ? "learned" : "") + session->PinAt(0), "");
  session->Select(0);
  Expect("chosen", Split(session->Output(0)).at(0), "T恤");
  session.reset();
  session.reset(Session::Open(shared_dir, user_dir, "fanstype", 1));
  Expect("fuzzy sounds", First(*session, "Bzan"), "B站");
  for (const auto& [schema, scheme] : {std::pair<const char*, const char*>{"fanstype_flypy", ""},
                                       {"fanstype_custom", "zh=v ch=i sh=u iu=q ei=w uan=r ue=t un=y uo=o ie=p ong=s iong=s ai=d en=f eng=g ang=h "
                                                           "an=j ing=k uai=k iang=l uang=l ou=z ia=x ua=x ao=c ui=v in=b iao=n ian=m ü=v er=r"}}) {
    session.reset();
    session.reset(Session::Open(shared_dir, user_dir, schema, 0, scheme));
    const auto first = [&](const std::string& keys) { return First(*session, keys); };
    Expect(std::string("double Pinyin, ") + schema, first("Txu") + first("txu") + first("QQhc") + first("Bvj"), "T恤T恤QQ号B站");
    Expect("shown in full", Type(*session, "QQhc").at(1), "QQ hao");
    session->Clear();
    Expect("other words with letters", Type(*session, "Kgenihc").at(1), "K ge ni hao");
    session->Clear();
    Expect("in a sentence", first("woirTxu"), "我穿T恤");
    Expect("behind what is usual", first("nihc") + place("qqhc", "QQ号"), "你好6");
    Expect("a semicolon ends it", Commit(*session, "Txu;"), "T恤；");
  }
  Open(session, shared_dir, user_dir, "fanstype_nine");
  Expect("nine keys, behind eight words and two emoji", place("TWT", "T恤") + " " + First(*session, "PPGAM"), "11 QQ号");
  Open(session, shared_dir, user_dir, "fanstype_fourteen");
  Expect("fourteen", First(*session, "QQGAO"), "QQ号");
}
}  // namespace

int main(int, char* argv[]) {
  std::unique_ptr<Session> session(Session::Open(argv[1], argv[2], "fanstype", 0));
  if (!session) return std::cout << "FAIL the engine does not start" << std::endl, 1;

  auto out = Type(*session, "nihao");
  Expect("composition", out.at(1), "ni hao");
  Expect("first candidate", out.at(2), "你好");
  session->Select(0);
  Expect("chosen", Split(session->Output(1)).at(0), "你好");

  Expect("sentence", Type(*session, "jintiantianqizhenbucuo").at(2), "今天天气真不错");
  session->Clear();
  out = Type(*session, "nidaogongsilema");
  Expect("a second guess at the sentence", out.at(3), "你到公司了吗");
  session->Clear();
  Expect("correction", Type(*session, "zhogn").at(2), "中");
  session->Clear();
  Expect("English word", Type(*session, "hello").at(2), "hello");
  session->Process(kReturn);
  Expect("Enter commits the letters", Split(session->Output(1)).at(0), "hello");
  Type(*session, "ni");
  session->Process(kBackSpace);
  Expect("Backspace", Split(session->Output(1)).at(1), "n");
  session->Clear();
  Expect("a comma ends the word", Type(*session, "nihao,").at(0), "你好，");
  session->Process(kBackSpace);
  session->Clear();
  Type(*session, "xiexie");
  session->Commit();
  Expect("commit", Split(session->Output(1)).at(0), "谢谢");

  for (char key : std::string("3.14")) session->Process(key);
  Expect("decimal point", Split(session->Output(1)).at(0), ".");
  session->Clear();

  auto offers = [&](const std::string& keys, const std::string& word) -> std::string {
    auto out = Type(*session, keys);
    session->Clear();
    return std::find(out.begin() + 2, out.end(), word) != out.end() ? "offered" : "missing";
  };

  // Today, the time and the day of the week, behind the usual first word
  setenv("TZ", "Asia/Shanghai", 1);
  tzset();
  const auto dates = [&](const std::string& keys) {
    const auto out = Type(*session, keys);
    session->Clear();
    return out.at(3) + "|" + out.at(4) + "|" + out.at(5);
  };
  const auto usual_word = [&](const std::string& keys) {
    const auto word = Type(*session, keys).at(2);
    session->Clear();
    return word;
  };
  SetTime(1798650300);  // 2026-12-30T17:05:00Z, when it is the next day in Shanghai
  Expect("today", dates("rq"), "2026年12月31日|2026-12-31|12月31日");
  Expect("the time", dates("sj"), "01:05|凌晨1:05|2026-12-31 01:05");
  Expect("the day of the week", dates("xq"), "星期四|周四|12月31日 星期四");
  Expect("the usual words before them", usual_word("rq") + usual_word("sj") + usual_word("xq"), "日期时间需求");
  SetTime(1798650300 + 11 * 3600);
  Expect("noon", dates("sj"), "12:05|中午12:05|2026-12-31 12:05");
  SetTime(1798650300 + 19 * 3600);
  Expect("the evening", dates("sj"), "20:05|晚上8:05|2026-12-31 20:05");
  Type(*session, "rq");
  session->Select(1);
  Expect("a date chosen", Split(session->Output(1)).at(0), "2026年12月31日");
  Type(*session, "rq");
  Expect("is not learned", session->IsLearned(1) ? "learned" : "not learned", "not learned");
  session->Clear();
  Expect("not within other letters", offers("rqi", "2026-12-31") + offers("rqsj", "2026-12-31"), "missingmissing");

  // Characters by their parts
  Expect("three cows", Type(*session, "uniuniuniu").at(2), "犇");
  session->Process(' ');
  Expect("chosen", Split(session->Output(1)).at(0), "犇");
  Expect("three horses, not simplified", offers("umamama", "骉"), "offered");
  Expect("four dragons are in no font", offers("ulonglonglonglong", "𪚥"), "missing");
  Expect("English words with u", Type(*session, "under").at(2), "under");
  session->Clear();
  Expect("and short ones", usual_word("up") + usual_word("us"), "upus");

  // Traditional characters, word by word
  const auto traditional = [&](const std::string& keys) {
    session->SetTraditional(true);
    const auto word = Type(*session, keys).at(2);
    session->Clear();
    session->SetTraditional(false);
    return word;
  };
  Expect("hair and to find have another 发 each", traditional("toufa") + traditional("faxian"), "頭髮發現");
  Expect("in the forms that are common today", traditional("yinwei") + traditional("mianbao"), "因為麵包");
  Expect("a sentence", traditional("jintiantianqizhenbucuo"), "今天天氣真不錯");
  Expect("off again", Type(*session, "toufa").at(2), "头发");
  session->SetTraditional(true);
  Expect("changed in the middle of a word", Split(session->Output(1)).at(2), "頭髮");
  session->Process(' ');
  Expect("commits them", Split(session->Output(1)).at(0), "頭髮");
  Expect("both for a single character", offers("fa", "發") + offers("fa", "髮"), "offeredoffered");
  Expect("an emoji beside them", offers("kan", "👀"), "offered");
  Expect("dates as well", dates("rq"), "2026年12月31日|2026-12-31|12月31日");
  auto forms = Type(*session, "shuji");
  const auto chosen_form = std::find(forms.begin() + 2, forms.end(), "書籍") - forms.begin() - 2;
  session->Select(static_cast<int>(chosen_form));
  Expect("a traditional word", Split(session->Output(0)).at(0), "書籍");
  session->Flush();
  Expect("is learned", Type(*session, "shuji").at(2), "書籍");
  Expect("and known as such", session->IsLearned(0) ? "learned" : "not learned", "learned");
  session->SetTraditional(false);
  Expect("in simplified characters", Split(session->Output(1)).at(2), "书籍");
  session->SetTraditional(true);
  session->Forget(0);
  Expect("and forgotten in either", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  session->SetTraditional(false);

  // Learning: something that is not the first choice moves up once chosen, and is still there after a restart
  auto before = Type(*session, "shishi");
  session->SetPrivate(true);
  session->Select(3);
  Expect("private choice", Split(session->Output(0)).at(0), before.at(5));
  Expect("is not learned", Type(*session, "shishi").at(2), before.at(2));
  session->Clear();
  session->SetPrivate(false);
  Type(*session, "shishi");
  session->Select(3);
  session->Output(0);
  session->Flush();
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("learned", Type(*session, "shishi").at(2), before.at(5));

  // Forgetting: back to the old order, also after a restart
  Expect("the learned word is known as such", session->IsLearned(0) ? "learned" : "not learned", "learned");
  Expect("the next one is not", session->IsLearned(1) ? "learned" : "not learned", "not learned");
  session->Forget(0);
  Expect("the word goes on after forgetting", Split(session->Output(1)).at(1), "shi shi");
  Expect("forgotten", Split(session->Output(1)).at(2), before.at(2));
  Expect("still in the dictionary", offers("shishi", before.at(5)), "offered");
  session->Flush();
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("forgotten for good", Type(*session, "shishi").at(2), before.at(2));
  Expect("nothing learned is left", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  // A sentence teaches its words as well
  Type(*session, "kaihui");
  Expect("not learned before", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  Type(*session, "jintianwanshangkaihui");
  session->Select(0);
  Expect("sentence with a word to learn", Split(session->Output(0)).at(0), "今天晚上开会");
  session->Flush();
  Expect("its last word", Type(*session, "kaihui").at(2), "开会");
  Expect("is learned from it", session->IsLearned(0) ? "learned" : "not learned", "learned");
  session->Forget(0);
  Expect("and forgotten", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  // Holding the emoji of a learned word must not forget the word
  out = Type(*session, "daxiao");
  const auto word = std::find(out.begin() + 2, out.end(), "大笑") - out.begin() - 2;
  session->Select(static_cast<int>(word));
  session->Output(0);
  session->Flush();
  out = Type(*session, "daxiao");
  Expect("a word with an emoji", out.at(2), "大笑");
  Expect("the word is learned", session->IsLearned(0) ? "learned" : "not learned", "learned");
  Expect("its emoji is not", session->IsLearned(1) ? "learned" : "not learned", "not learned");
  session->Clear();
  // A phrase that the dictionary does not have, put together from its parts
  Type(*session, "fantaipu");
  std::string made;
  for (int part = 0; part < 3 && made.empty(); part++) {
    session->Select(0);
    made = Split(session->Output(0)).at(0);
  }
  session->Flush();
  Expect("a new phrase is offered whole", Type(*session, "fantaipu").at(2), made);
  Expect("because it was learned", session->IsLearned(0) ? "learned" : "not learned", "learned");
  session->Forget(0);
  Expect("and can be forgotten", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();

  // Fuzzy sounds: each pair on its own finds the word typed the wrong way round, and nothing else changes
  const std::vector<std::vector<std::string>> fuzzy = {
      {"zongguo", "中国", "sangdian", "商店"},   // z c s = zh ch sh
      {"lanfang", "南方", "nanse", "蓝色"},      // n = l
      {"hangfa", "方法", "fenhao", "很好"},      // f = h
      {"lenshi", "认识", "rengjing", "冷静"},      // r = l
      {"shanhai", "上海", "tiangtang", "天堂"},  // an = ang
      {"fenzheng", "风筝", "zhengzheng", "真正"},  // en = eng
      {"beijin", "北京", "yingwei", "因为"},     // in = ing
  };
  for (size_t i = 0; i < fuzzy.size(); i++) {
    session.reset();
    session.reset(Session::Open(argv[1], argv[2], "fanstype", 1u << i));
    for (size_t j = 0; j < fuzzy[i].size(); j += 2) {
      Expect(fuzzy[i][j] + " for " + fuzzy[i][j + 1], offers(fuzzy[i][j], fuzzy[i][j + 1]), "offered");
    }
    Expect("what was really typed stays first", Type(*session, "nihao").at(2), "你好");
    session->Clear();
  }
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", (1u << fuzzy.size()) - 1));
  Expect("all at once", Type(*session, "jintiantianqizhenbucuo").at(2), "今天天气真不错");
  session->Clear();
  Expect("lenggou for 能够 (n = l)", offers("lenggou", "能够"), "offered");
  Expect("renggou for 能够 (r = l = n)", offers("renggou", "能够"), "missing");
  Expect("zangsi for 展示 (two pairs in one syllable)", offers("zangsi", "展示"), "offered");
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("off again", offers("zongguo", "中国"), "missing");

  // The user's own phrases, in a file like the one that RimeEngine.kt writes
  const auto file = std::filesystem::path(argv[2]) / "custom_phrase.txt";
  const std::string mail = "me@example.com", road = "#1 在路上，马上到 👋", again = " 稍后回复你", birthday = "生日";
  session.reset();
  std::ofstream(file) << "# no comment\n"
                      << mail << "\tyx\t4\n" << road << "\tyx\t3\n" << again << "\tyx\t2\n" << "你好呀\tnihao\t1\n"
                      << birthday << "\trq\t1\n";
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 1));
  out = Type(*session, "yx");
  Expect("a phrase comes first", out.at(2), mail);
  Expect("then the others in their order", out.at(3) + "|" + out.at(4), road + "|" + again);
  Expect("and what else begins with the letters", out.size() > 6 ? "offered" : "missing", "offered");
  Expect("a phrase is not learned", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Process(' ');
  Expect("Space commits it", Split(session->Output(1)).at(0), mail);
  Expect("a comma as well", Type(*session, "yx,").at(0), mail + "，");
  for (int i = 0; i < 3; i++) {
    Type(*session, "yx");
    session->Select(1);
    Expect("another one chosen", Split(session->Output(1)).at(0), road);
  }
  Expect("the order stays", Type(*session, "yx").at(2), mail);
  session->Clear();
  Expect("not for a part of the letters", offers("y", mail), "missing");
  Expect("nor for more", offers("yxy", mail), "missing");
  out = Type(*session, "nihao");
  Expect("before a word with the same letters", out.at(2) + "|" + out.at(3), "你好呀|你好");
  session->Clear();
  out = Type(*session, "rq");
  Expect("the dates behind it and the usual word", out.at(2) + "|" + out.at(3) + "|" + out.at(4), birthday + "|日期|2026年12月31日");
  session->Clear();
  session->SetTraditional(true);
  Expect("as the user wrote it", Type(*session, "yx").at(3), road);
  session->Clear();
  session->SetTraditional(false);
  Expect("other words as before", Type(*session, "jintiantianqizhenbucuo").at(2), "今天天气真不错");
  session->Clear();
  Expect("fuzzy sounds as well", offers("zongguo", "中国"), "offered");
  session->SetPrivate(true);
  Expect("also in private", offers("yx", mail), "offered");
  session->SetPrivate(false);
  session->Flush();
  session.reset();
  std::filesystem::remove(file);
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("gone without the file", offers("yx", mail), "missing");
  Expect("and nothing learned from it", offers("yx", road), "missing");

  // Double Pinyin: two keys for each syllable, and everything else as before
  const std::vector<std::vector<std::string>> schemes = {
      // 你好, 中国, 双, 爱, 今天 and 星星, where ing may be on the semicolon
      {"fanstype_flypy", "nihc", "vsgo", "ul", "ai", "jbtm", "xkxk"},
      {"fanstype_ziranma", "nihk", "vsgo", "ud", "ai", "jntm", "xyxy"},
      {"fanstype_mspy", "nihk", "vsgo", "ud", "ol", "jntm", "x;x;"},
      {"fanstype_sogou", "nihk", "vsgo", "ud", "ol", "jntm", "x;x;"},
      {"fanstype_abc", "nihk", "asgo", "vt", "ol", "jctw", "xyxy"},
      {"fanstype_ziguang", "nihq", "uhgo", "ig", "op", "jytf", "x;x;"},
      {"fanstype_jiajia", "nihd", "vygo", "ih", "as", "jltj", "xqxq"},
  };
  const std::vector<std::string> words = {"你好", "中国", "双", "爱", "今天", "星星"};
  for (const auto& scheme : schemes) {
    session.reset();
    session.reset(Session::Open(argv[1], argv[2], scheme[0].c_str(), 0));
    Expect("the engine starts with", session ? scheme[0] : "nothing", scheme[0]);
    for (size_t i = 0; i < words.size(); i++) Expect(scheme[i + 1], Type(*session, scheme[i + 1]).at(2), words[i]), session->Clear();
    Expect("shown in full", Type(*session, scheme[2]).at(1), "zhong guo");
    session->Process(kReturn);
    Expect("Enter commits the keys", Split(session->Output(1)).at(0), scheme[2]);
    Expect("English word", offers("hello", "hello"), "offered");
    Expect("traditional", traditional(scheme[2]), "中國");
    const auto syllable = Type(*session, "sj");
    const auto time = std::find(syllable.begin(), syllable.end(), "2026-12-31 20:05");
    // san, unless j is not an there and the keys are no syllable
    const bool is_syllable = scheme[0] != "fanstype_ziguang" && scheme[0] != "fanstype_jiajia";
    Expect("the time behind five others", std::to_string(time - syllable.begin() - 2), is_syllable ? "7" : "2");
    session->Clear();
    Expect("no characters by their parts", offers("uniuniuniu", "犇"), "missing");
    for (char key : std::string(";")) session->Process(key);
    Expect("a semicolon on its own", Split(session->Output(1)).at(0), "；");
    Expect("behind a word", Type(*session, scheme[1] + ";").at(0), "你好；");
    const bool has_semicolon = scheme[0] == "fanstype_mspy" || scheme[0] == "fanstype_sogou" || scheme[0] == "fanstype_ziguang";
    Expect("what ends a syllable", Ending(*session, scheme[1], "a,;1"), ",;1");
    Expect("and half of one", Ending(*session, scheme[1].substr(0, 3), "a,;1"), has_semicolon ? ",1" : ",;1");
    Expect("behind a syllable of the user's own", Type(*session, scheme[3] + "'" + scheme[3] + ";").at(0).substr(0, 3), "双");
  }
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype_flypy", 1));
  Expect("fuzzy sounds in double Pinyin", offers("zsgo", "中国"), "offered");
  // Words are learned for all ways of typing
  before = Type(*session, "uiui");
  session->Select(3);
  session->Output(0);
  session->Flush();
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("learned in double Pinyin", Type(*session, "shishi").at(2), before.at(5));
  session->Forget(0);
  session->Clear();
  Expect("full Pinyin without the fuzzy sounds", offers("zongguo", "中国"), "missing");

  // Going back to a word of which a part was chosen
  out = Type(*session, "nihao");
  const auto part = std::find(out.begin() + 2, out.end(), "你");
  Expect("a part of the word", part != out.end() ? "offered" : "missing", "offered");
  session->Select(static_cast<int>(part - out.begin() - 2));
  session->Process(kBackSpace);
  session->Process(' ');
  Expect("the first candidate again", Split(session->Output(1)).at(0), "你好");
  session->Clear();

  // Nine keys: A D G J M P T W, shown as the Pinyin of the first candidate
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype_nine", 0));
  auto readings = [&] {
    std::string all;
    for (const auto& reading : session->Readings()) all += (all.empty() ? "" : " ") + reading;
    return all;
  };
  auto pick = [&](const std::string& reading) {
    const auto all = session->Readings();
    session->PickReading(static_cast<int>(std::find(all.begin(), all.end(), reading) - all.begin()));
  };
  Expect("traditional on nine keys", traditional("WGMMGGTM"), "中國");
  out = Type(*session, "MGGAM");
  Expect("nine keys", out.at(2), "你好");
  Expect("shown in Pinyin", out.at(1), "ni hao");
  // A keyboard that is connected to the phone has the letters themselves, also together with the keys
  session->Clear();
  Expect("letters on nine keys", Type(*session, "nihao").at(2), "你好");
  session->Clear();
  Expect("letters are not their keys", Type(*session, "ok").at(1), "o k");
  session->Clear();
  Expect("keys and then letters", Type(*session, "MGhao").at(2), "你好");
  session->Clear();
  Expect("letters and then keys", Type(*session, "niGAM").at(2), "你好");
  session->Clear();
  out = Type(*session, "MGGAM");
  Expect("also the second time", Split(session->Output(1)).at(1), "ni hao");
  Expect("the most likely reading first", readings(), "ni mi");
  pick("mi");
  out = Split(session->Output(60));
  Expect("picked", out.at(1).substr(0, 3), "mi'");
  Expect("its characters", std::find(out.begin() + 2, out.end(), "米") != out.end() ? "offered" : "missing", "offered");
  Expect("not those of the others", std::find(out.begin() + 2, out.end(), "你") != out.end() ? "offered" : "missing", "missing");
  Expect("then the next syllable", readings().find("hao") != std::string::npos ? "offered" : readings(), "offered");
  session->Process(kBackSpace);
  Expect("Backspace takes it back", Split(session->Output(1)).at(1), "ni hao");
  pick("ni");
  pick("gao");
  Expect("both picked", Split(session->Output(1)).at(1), "ni'gao'");
  Expect("nothing left to pick", readings(), "");
  session->Process(kBackSpace);
  session->Process(kBackSpace);
  Expect("Backspace twice: a key less", Split(session->Output(1)).at(1), "ni'ha");
  session->Clear();
  pick("ni");
  Expect("nothing to pick without keys", Split(session->Output(1)).at(1), "");
  Type(*session, "MG");
  pick("ni");
  Expect("goes on after a picked syllable", Type(*session, "GAM").at(1), "ni'hao");
  session->Process(' ');
  Expect("and is committed", Split(session->Output(1)).at(0), "你好");
  Type(*session, "MGG");
  pick("ni");
  Type(*session, "A");
  session->Process(kBackSpace);
  session->Process(kBackSpace);
  session->Process(kBackSpace);
  Expect("the delimiter goes with the letter before it", Split(session->Output(1)).at(1), "n");
  session->Clear();
  out = Type(*session, "WW");
  Expect("the first letters of a word", std::find(out.begin() + 2, out.end(), "微信") != out.end() ? "offered" : "missing", "offered");
  session->Select(static_cast<int>(std::find(out.begin() + 2, out.end(), "微信") - out.begin() - 2));
  session->Output(0);
  session->Flush();
  Expect("which are learned as well", Type(*session, "WW").at(2), "微信");
  session->Forget(0);
  Expect("and forgotten", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  Expect("whole syllables before them", Type(*session, "WGMMG").at(1).find(' ') == std::string::npos ? "one" : "two", "one");
  session->Clear();
  Expect("a syllable that is not complete", Type(*session, "MGGA").at(1), "ni ha");
  session->Clear();
  Expect("a delimiter of the user's own", Type(*session, "WG'AM").at(1).substr(2, 1), "'");
  session->Clear();
  Expect("sentence", Type(*session, "MGWGAMWAGWAGMAJG").at(2), "你现在在哪里");
  session->Select(1);
  session->Clear();
  // Part of a word chosen: the rest is still in Pinyin
  Type(*session, "MGGAM");
  const auto offered = Split(session->Output(60));
  const auto single = std::find(offered.begin() + 2, offered.end(), "你");
  Expect("a single character", single != offered.end() ? "offered" : "missing", "offered");
  session->Select(static_cast<int>(single - offered.begin() - 2));
  Expect("then the rest", Split(session->Output(1)).at(1), "你hao");
  Expect("which can be picked too", readings().substr(0, 3), "hao");
  session->Process(kBackSpace);
  Expect("Backspace brings the whole word back", Split(session->Output(1)).at(1), "ni hao");
  session->Process(' ');
  Expect("with its first candidate", Split(session->Output(1)).at(0), "你好");
  // Keys that the candidate leaves over are letters and never the names of the keys
  Type(*session, "MGGAMWWWWWW");
  Expect("letters left over", Split(session->Output(1)).at(1), "ni haoWWWWWW");
  session->Commit();
  Expect("are committed as such", Split(session->Output(1)).at(0), "你好wwwwww");
  Expect("what ends a word", Ending(*session, "MGGAM", "Ga;`'"), ";`");
  Expect("before a semicolon too", Type(*session, "MGGAMWWWWWW;").at(0), "你好wwwwww；");
  Expect("and a comma", Type(*session, "MGGAMWWWWWW,").at(0), "你好wwwwww，");
  Expect("letters that could be a word of their own", Type(*session, "MGGAMJJ,").at(0), "你好jj，");
  Expect("nothing left over", Type(*session, "MGGAM,").at(0), "你好，");
  Expect("letters only", Type(*session, "WWWWWW,").at(0), "wwwwww，");
  // Only the beginning of a syllable picked
  Type(*session, "WW");
  pick("w");
  Expect("a first letter", readings().find("x") != std::string::npos ? "offered" : readings(), "offered");
  pick("x");
  out = Split(session->Output(60));
  Expect("and another", std::find(out.begin() + 2, out.end(), "微信") != out.end() ? "offered" : "missing", "offered");
  session->Clear();
  // Whatever is offered must lead to a candidate for all keys, if there was one before. Keys left over are in upper case.
  const auto covers = [](const std::vector<std::string>& shown) {
    return shown.size() > 2 && std::none_of(shown[1].begin(), shown[1].end(), [](char c) { return c >= 'A' && c <= 'Z'; });
  };
  for (const char* keys : {"M", "WW", "JJ", "MGGAM", "WGMMG", "WGMM", "MGWGAMWAG", "GGAMWAGWAG", "PGWGTP", "WWPJ", "WWPJW", "WW'PJ",
                           "W''W", "AGATJ", "AGGAT", "DWPJG", "AGATJAGATJ", "MG'GAMWA"}) {
    const bool is_covered = covers(Type(*session, keys));
    session->Clear();
    for (size_t i = 0;; i++) {
      Type(*session, keys);
      const auto all = session->Readings();
      if (all.empty()) Expect(std::string(keys) + " to pick from", "nothing", "something");
      if (i >= all.size()) break;
      session->PickReading(static_cast<int>(i));
      const auto shown = Split(session->Output(1));
      if (shown.size() < 3 || (is_covered && !covers(shown))) {
        Expect(std::string(keys) + " as " + all[i], shown.at(1), "a candidate for all keys");
      }
      session->Clear();
    }
    session->Clear();
  }
  out = Type(*session, "W'W");
  Expect("first letters with a delimiter", std::find(out.begin() + 2, out.end(), "微信") != out.end() ? "offered" : "missing", "offered");
  session->Clear();
  Type(*session, "MGGAM'");
  session->Process(kBackSpace);
  Expect("Backspace takes only a delimiter of the user's own", Split(session->Output(1)).at(1), "ni hao");
  session->Clear();
  for (char key : std::string("3.14")) session->Process(key);
  Expect("digits are digits", Split(session->Output(1)).at(0), ".");
  session->Clear();
  std::ofstream(file) << "# no comment\n" << mail << "\tWW\t1\n" << mail << "\tyx\t1\n";
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype_nine", 1));
  out = Type(*session, "WW");
  Expect("a phrase on nine keys", out.at(2), mail);
  Expect("shows letters and no keys", out.at(1).find('W') == std::string::npos ? "letters" : out.at(1), "letters");
  session->Clear();
  Expect("the same by its letters", Type(*session, "yx").at(2), mail);
  session->Clear();
  Expect("fuzzy sounds on nine keys", offers("WMMGGTM", "中国"), "offered");
  session.reset();
  std::filesystem::remove(file);

  // Words that the user has fixed to the first place
  const auto open_as = [&](const char* schema) {
    session.reset();
    session.reset(Session::Open(argv[1], argv[2], schema, 0));
  };
  const auto at = [&](const std::string& word) {
    const auto all = Split(session->Candidates(0, 300));
    return static_cast<int>(std::find(all.begin(), all.end(), word) - all.begin());
  };
  const auto pin_at = [&](int index) {
    const auto pin = Split(session->PinAt(index));
    return pin.empty() ? "no word" : pin.at(0) + "|" + pin.at(1);
  };
  const auto pin_of = [&](const std::string& keys, const std::string& word) {
    Type(*session, keys);
    const auto pin = pin_at(at(word));
    session->Clear();
    return pin;
  };
  const auto top = [&](const std::string& keys, int count = 1) {
    const auto out = Type(*session, keys);
    session->Clear();
    std::string words;
    for (int i = 0; i < count; i++) words += (i ? "|" : "") + out.at(2 + i);
    return words;
  };
  open_as("fanstype");
  const auto usually = top("shishi", 3);
  Type(*session, "shishi");
  const int place = at("史诗");
  Expect("a word further down", place > 2 && place < 300 ? "offered" : "missing", "offered");
  Expect("how it is fixed", pin_at(place), "shi shi|史诗");
  session->SetPins({"shi shi", "史诗"});
  out = Split(session->Output(300));
  Expect("comes first at once", out.at(1) + "|" + out.at(2), "shi shi|史诗");
  Expect("before the others in their order", out.at(3) + "|" + out.at(4) + "|" + out.at(5), usually);
  Expect("and only once", std::to_string(std::count(out.begin(), out.end(), "史诗")), "1");
  Expect("is not learned by that", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Process(' ');
  Expect("Space commits it", Split(session->Output(1)).at(0), "史诗");
  session->Flush();
  Type(*session, "shishi");
  Expect("is learned like any other", session->IsLearned(0) ? "learned" : "not learned", "learned");
  session->Forget(0);
  Expect("and forgotten, but stays first", Split(session->Output(1)).at(2), "史诗");
  session->Clear();
  Expect("with a mark between the syllables", top("shi'shi"), "史诗");
  Expect("not for the first letters", top("ss") == "史诗" ? "first" : "as before", "as before");
  Expect("nor in the middle of a sentence", top("jintiantianqizhenbucuo"), "今天天气真不错");
  Type(*session, "shishiqiushi");
  Expect("a longer word before it", Split(session->Output(1)).at(2), "实事求是");
  out = Split(session->Candidates(0, 300));
  const auto shorter = std::find_if(out.begin(), out.end(), [&](const auto& word) { return usually.find(word) != std::string::npos || word == "史诗"; });
  Expect("for a part of the keys the first as well", shorter == out.end() ? "none" : *shorter, "史诗");
  session->Select(static_cast<int>(shorter - out.begin()));
  out = Split(session->Output(5));
  Expect("and the rest goes on", out.at(1), "史诗qiu shi");
  session->SetPins({"shi shi", "史诗", "qiu shi", out.at(4)});
  Expect("with words of its own", Split(session->Output(1)).at(2), out.at(4));
  Expect("behind the one that was chosen", Split(session->Output(1)).at(1), "史诗qiu shi");
  session->Clear();
  // Two for the same keys, then other kinds of words
  session->SetPins({"shi shi", "失势", "shi shi", "史诗", "xi an", "西安", "s", "是", "hello", "hello", "xiang fa", "想法"});
  Expect("two in their order", top("shishi", 2), "失势|史诗");
  Expect("another way to divide the letters", top("xian"), "西安");
  Expect("a single letter", top("s"), "是");
  Expect("how a word for its first letters is fixed", pin_of("ss", "实施"), "s s|实施");
  Expect("an English word", pin_of("hello", "hello"), "hello|hello");
  Expect("a date is no word", pin_of("rq", "2026-12-31"), "no word");
  Expect("nor is an emoji", pin_of("daxiao", "😄"), "no word");
  const auto guess = Split(Type(*session, "nidaogongsilema").at(3) + '\0').at(0);
  session->Clear();
  Expect("a sentence", pin_of("nidaogongsilema", guess), "ni dao gong si le ma|" + guess);
  session->SetPins({"ni dao gong si le ma", guess});
  Expect("comes first", top("nidaogongsilema"), guess);
  // In traditional characters
  session->SetPins({"tou fa", "头发", "fa", "髮"});
  session->SetTraditional(true);
  Expect("fixed in simplified characters", top("toufa"), "頭髮");
  Type(*session, "toufa");
  Expect("and known as such", pin_at(0), "tou fa|头发");
  session->Clear();
  Expect("one of two forms", top("fa"), "髮");
  session->SetPins({"fa", "发"});
  Type(*session, "fa");
  Expect("the first form is the one that is fixed", Split(session->Output(1)).at(2) + " " + pin_at(0), "發 fa|发");
  Expect("and the other one can be", pin_at(at("髮")), "fa|髮");
  session->Clear();
  session->SetPins({"fa", "髮", "fa", "发"});
  Expect("both of them", top("fa", 2), "髮|發");
  session->SetTraditional(false);
  Expect("which is not there in simplified ones", top("fa") == "髮" ? "first" : "as before", "as before");
  session->SetPins({});
  Expect("without them as before", top("shishi", 3), usually);
  // The same in all ways of typing
  const std::vector<std::string> fixed = {"shi shi", "史诗", "zhong guo", "种过", "xing xing", "行星", "lv se", "绿色", "yuan", "圆"};
  const std::vector<std::vector<std::string>> typed = {
      {"fanstype", "shishi", "yuan", "lvse"}, {"fanstype_flypy", "uiui", "yr", "lvse"}, {"fanstype_ziranma", "uiui", "yr", "lvse"},
      {"fanstype_mspy", "uiui", "yr", "lyse"}, {"fanstype_sogou", "uiui", "yr", "lyse"}, {"fanstype_abc", "vivi", "yp", "lvse"},
      {"fanstype_ziguang", "iiii", "yl", "lvse"}, {"fanstype_jiajia", "iiii", "yc", "lvse"}, {"fanstype_nine", "PGGPGG", "WTAM", "JTPD"},
  };
  for (const auto& keys : typed) {
    open_as(keys[0].c_str());
    Expect(keys[0], pin_of(keys[1], "史诗") + " " + pin_of(keys[2], "圆") + " " + pin_of(keys[3], "绿色"), "shi shi|史诗 yuan|圆 lv se|绿色");
    session->SetPins(fixed);
    Expect("first with these keys", top(keys[1]) + top(keys[2]) + top(keys[3]), "史诗圆绿色");
  }
  // The first candidate is read in another way
  open_as("fanstype_ziranma");
  Expect("Chinese where the letters are an English word", pin_of("also", "爱所"), "ai suo|爱所");
  session->SetPins({"ai suo", "爱所"});
  Expect("comes first there", top("also", 2), "爱所|also");
  session.reset(nullptr);
  session.reset(Session::Open(argv[1], argv[2], "fanstype_nine", 1));
  Expect("with a fuzzy sound on nine keys", pin_of("WGMMG", "总"), "zong|总");
  session->SetPins({"zong", "总"});
  Expect("comes first with the keys for the other sound", top("WGMMG"), "总");
  open_as("fanstype_nine");
  // On nine keys the same keys spell more than one word
  session->SetPins({"mi", "米", "ni", "妮", "ni hao", "拟好"});
  Expect("the latest one for the same keys", top("MG", 2), "米|妮");
  Type(*session, "MG");
  pick("ni");
  Expect("the one that is spelled that way", Split(session->Output(1)).at(2), "妮");
  session->Clear();
  Type(*session, "MGGAM");
  Expect("the word", Split(session->Output(1)).at(2), "拟好");
  Expect("and its Pinyin", Split(session->Output(1)).at(1), "ni hao");
  pick("ni");
  Expect("with a syllable picked", Split(session->Output(1)).at(2), "拟好");
  session->SetPins({});
  Expect("gone while typing", Split(session->Output(1)).at(2), "你好");
  session->Clear();
  Expect("the first letters", pin_of("WW", "微信"), "w x|微信");
  // Before a phrase of the user's own
  session.reset();
  std::ofstream(file) << "# no comment\n" << mail << "\tnihao\t1\n";
  open_as("fanstype");
  Expect("a phrase is no word", pin_of("nihao", mail), "no word");
  session->SetPins({"ni hao", "你好"});
  Expect("comes behind", top("nihao", 2), "你好|" + mail);
  session.reset();
  std::ofstream(file) << "# no comment\n" << mail << "\tdz\t1\n";
  open_as("fanstype_flypy");
  Expect("a phrase in double Pinyin", top("dz"), mail);
  session->SetPins({"dou", "都"});
  Expect("comes behind there as well", top("dz", 2), "都|" + mail);
  session.reset();
  std::filesystem::remove(file);
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("a new session has none", top("shishi", 3), usually);
  session.reset();

  // Fourteen keys: A B C D E G J L M O Q T U Z, otherwise like nine
  open_as("fanstype_fourteen");
  out = Type(*session, "BUGAO");
  Expect("fourteen keys", out.at(2) + " " + out.at(1), "你好 ni hao");
  Expect("the readings for them", readings(), "ni bu bi nu");
  pick("bu");
  Expect("one picked", Split(session->Output(1)).at(1).substr(0, 3), "bu'");
  session->Process(kBackSpace);
  Expect("and taken back", Split(session->Output(1)).at(1), "ni hao");
  session->Clear();
  Expect("a sentence on them", top("JUBTUABTUABQUZGEBBUCUO"), "今天天气真不错");
  Expect("the first letters there", offers("QZ", "微信"), "offered");
  Expect("traditional", traditional("ZGOBGGUO"), "中國");
  Expect("a comma ends the word there", Type(*session, "BUGAO,").at(0), "你好，");
  session->SetPins({"ni hao", "拟好"});
  Expect("a fixed word", top("BUGAO"), "拟好");
  session->SetPins({});
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype_fourteen", 1));
  Expect("fuzzy sounds on fourteen keys", offers("ZOBGGUO", "中国"), "offered");
  session.reset();
  std::ofstream(file) << "# no comment\n" << mail << "\tTZ\t1\n";
  open_as("fanstype_fourteen");
  Expect("a phrase on fourteen keys", top("TZ"), mail);
  session.reset();
  std::filesystem::remove(file);

  // A scheme of the user's own. Those that come with the app, written in that way, type the same.
  const auto open_own = [&](const std::string& scheme, unsigned fuzzy = 0) {
    session.reset();
    session.reset(Session::Open(argv[1], argv[2], "fanstype_custom", fuzzy, scheme.c_str()));
  };
  const std::vector<std::string> owns = {
      "zh=v ch=i sh=u iu=q ei=w uan=r ue=t un=y uo=o ie=p ong=s iong=s ai=d en=f eng=g ang=h an=j ing=k uai=k iang=l uang=l "
      "ou=z ia=x ua=x ao=c ui=v in=b iao=n ian=m ü=v er=r",
      "zh=v ch=i sh=u iu=q ia=w ua=w uan=r ue=t ing=y uai=y uo=o un=p ong=s iong=s iang=d uang=d en=f eng=g ang=h an=j ao=k ai=l "
      "ei=z ie=x iao=c ui=v ou=b in=n ian=m ü=v er=r",
      "zh=v ch=i sh=u iu=q ia=w ua=w uan=r ue=t uai=y ü=y uo=o un=p ong=s iong=s iang=d uang=d en=f eng=g ang=h an=j ao=k ai=l ing=; "
      "ei=z ie=x iao=c ui=v ou=b in=n ian=m er=r zero=o",
      "zh=v ch=i sh=u iu=q ia=w ua=w uan=r ue=t uai=y ü=y uo=o un=p ong=s iong=s iang=d uang=d en=f eng=g ang=h an=j ao=k ai=l ing=; "
      "ei=z ie=x iao=c ui=v ou=b in=n ian=m er=r zero=o",
      "zh=a ch=e sh=v ei=q ian=w iu=r iang=t uang=t ing=y uo=o uan=p ong=s iong=s ia=d ua=d en=f eng=g ang=h an=j ao=k ai=l iao=z "
      "ie=x in=c uai=c ou=b un=n ue=m ui=m ü=v er=r zero=o",
      "zh=u ch=a sh=i ao=q en=w an=r eng=t in=y uai=y uo=o ai=p ang=s ie=d ian=f iang=g uang=g ong=h iong=h iu=j ei=k uan=l ing=; "
      "ou=z ia=x ua=x iao=b ue=n ui=n un=m ü=v er=j zero=o",
      "zh=v ch=u sh=i ing=q ei=w en=r eng=t ong=y iong=y uo=o ou=p ai=s ao=d an=f ang=g iang=h uang=h ian=j iao=k in=l un=z uai=x "
      "ue=x uan=c ui=v ia=b ua=b iu=n ie=m ü=v er=q zero=o",
  };
  const std::vector<std::string> longer = {
      "jbtmtmqivfbuco", "jntmtmqivfbuco", "jntmtmqivfbuco", "jntmtmqivfbuco", "jctwtwqiafbueo", "jytftfqiuwbuao", "jltjtjqivrbuuo"};
  for (size_t i = 0; i < owns.size(); i++) {
    const auto& scheme = schemes[i];
    std::vector<std::string> usual;
    open_as(scheme[0].c_str());
    for (size_t j = 1; j < scheme.size(); j++) usual.push_back(top(scheme[j], 8));
    const auto sentence = top(longer[i], 2);
    Type(*session, longer[i]);
    const auto shown = Split(session->Output(1)).at(1);
    open_own(owns[i]);
    for (size_t j = 1; j < scheme.size(); j++) Expect("own " + scheme[0] + " " + scheme[j], top(scheme[j], 8), usual[j - 1]);
    Expect("its sentences", top(longer[i], 2), sentence);
    Expect("shown in full", Type(*session, longer[i]).at(1), shown);
    session->Clear();
    for (char key : std::string(";")) session->Process(key);
    Expect("a semicolon on its own", Split(session->Output(1)).at(0), "；");
    Expect("behind a word", Type(*session, scheme[1] + ";").at(0), "你好；");
  }
  Expect("the beginning of a syllable", Type(*session, "nihdv").at(1), "ni hao zh");
  session->Process(kReturn);
  Expect("Enter commits the keys as well", Split(session->Output(1)).at(0), "nihdv");
  const auto english = Type(*session, "hello");
  Expect("English", english.at(2) + " " + english.at(1), "hello hello");
  session->Clear();
  // Something that none of the others has
  const auto mine = std::regex_replace(std::regex_replace(owns[0], std::regex("ao=c"), "ao=;"), std::regex("zh=v"), "zh=a");
  open_own(mine + " zero=e");
  Expect("a scheme of one's own", top("nih;") + top("asgo") + top("ed") + top("er"), "你好中国爱而");
  Expect("the other keys no longer", offers("nihc", "你好") + offers("vsgo", "中国"), "missingmissing");
  Expect("traditional", traditional("asgo"), "中國");
  Expect("how a word in it is fixed", pin_of("uiui", "史诗"), "shi shi|史诗");
  session->SetPins({"shi shi", "史诗"});
  Expect("and comes first", top("uiui"), "史诗");
  for (const auto& [keys, word] : {std::pair<std::string, std::string>{"a", "种"}, {"gea", "各种"}, {"u", "上"}}) {
    session->SetPins({});
    const auto pin = pin_of(keys, word);
    session->SetPins({pin.substr(0, pin.find('|')), word});
    Type(*session, keys);
    Expect("fixed for the beginning of a syllable, " + keys, Split(session->Output(1)).at(2) + " " + pin_at(0), word + " " + pin);
    Expect("shown as before", Split(session->Output(1)).at(1), pin.substr(0, pin.find('|')));
    session->Clear();
  }
  session->SetPins({});
  open_own(mine, 1);
  Expect("fuzzy sounds as well", offers("zsgo", "中国"), "offered");
  open_own("zh=v iu=q");
  Expect("an incomplete one types what it can", top("ni") + top("vi"), "你只");
  // What is left of a write that was interrupted
  session.reset();
  const auto built = std::filesystem::path(argv[2]) / "build";
  for (const char* name : {"fanstype_custom.prism.bin", "fanstype_custom.schema.yaml"}) std::filesystem::resize_file(built / name, 100);
  open_own(mine);
  Expect("made anew after an interrupted write", top("nih;"), "你好");
  open_as("fanstype");
  Expect("full Pinyin has nothing of it", top("zhongguo") + std::to_string(std::filesystem::is_empty(built)), "中国1");

  // Learned words on another phone: a directory of its own stands for it
  const auto here = std::filesystem::path(argv[2]), there = here / "there";
  const auto open = [&](const std::filesystem::path& user, const char* schema = "fanstype") {
    session.reset();  // before the next one opens the same words
    std::filesystem::create_directories(user / "import");
    session.reset(Session::Open(argv[1], user.c_str(), schema, 0));
  };
  const auto import = [&](const std::string& words, const char* name = "words") {
    std::ofstream(there / "import" / name) << words;
    open(there);
  };
  const auto choose = [&](const std::string& keys, const std::string& word) {
    const auto out = Type(*session, keys);
    const auto found = std::find(out.begin() + 2, out.end(), word);
    if (found == out.end()) Expect("choosing " + word, "missing", "offered");
    session->Select(static_cast<int>(found - out.begin()) - 2);
    session->Output(0);
    session->Flush();
  };
  const auto first = [&](const std::string& keys) {
    const auto out = Type(*session, keys);
    session->Clear();
    return out.at(2);
  };
  const auto records = [](const std::string& words) { return std::count(words.begin(), words.end(), '\n'); };
  open(here);
  const auto usual = Type(*session, "shishi");
  session->Clear();
  for (int i = 0; i < 3; i++) choose("shishi", usual.at(6));
  const auto snapshot = session->Words();
  Expect("a snapshot has the name of the dictionary", snapshot.find("#@/db_name\trime_ice\n") != std::string::npos ? "yes" : "no", "yes");
  Expect("and the word", snapshot.find("shi shi \t" + usual.at(6) + "\tc=3 ") != std::string::npos ? "yes" : "no", "yes");
  open(there);
  Expect("nothing learned on a new phone", first("shishi") == usual.at(6) ? "learned" : "not learned", "not learned");
  const auto other = Type(*session, "yiyi");
  session->Clear();
  choose("yiyi", other.at(5));
  import(snapshot);
  Expect("the word from the snapshot", first("shishi"), usual.at(6));
  Expect("and the one learned here", first("yiyi"), other.at(5));
  Expect("the snapshot is gone", std::filesystem::is_empty(there / "import") ? "yes" : "no", "yes");
  const auto once = session->Words();
  import(snapshot);
  Expect("the same again changes nothing", session->Words() == once ? "yes" : "no", "yes");
  open(there, "fanstype_flypy");
  Expect("in double Pinyin", first("uiui"), usual.at(6));
  open(there, "fanstype_nine");
  Expect("on nine keys", first("PGGPGG"), usual.at(6));
  // Someone who has typed for years: what was learned here must not count as forgotten for as long
  import("#@/tick\t3000000\nce shi \t测侍\tc=9 d=5 t=2999990\nold \t旧\tc=1 d=1 t=1\n", "years");
  Expect("a word from a long time of typing", first("ceshi"), "测侍");
  Expect("and still the one learned here", first("yiyi"), other.at(5));
  choose("shijian", "时间");
  Expect("which goes on learning", session->Words().find("\t时间\tc=1 d=1 t=3000001\n") != std::string::npos ? "yes" : "no", "yes");
  // The settings page reads the words while the keyboard is in use
  std::atomic<bool> is_typing = true;
  size_t fewest = session->Words().size();
  std::thread reader([&, words = session.get()] {
    while (is_typing) fewest = std::min(fewest, words->Words().size());
  });
  for (int i = 0; i < 300; i++) choose("shijian", "时间");
  is_typing = false;
  reader.join();
  Expect("reading while typing", fewest > snapshot.size() ? "complete" : "incomplete", "complete");
  // Forgotten here, so it stays that way
  Type(*session, "yiyi");
  session->Forget(0);
  session->Clear();
  import(once);
  Expect("a forgotten word", first("yiyi"), other.at(2));
  const auto count = records(session->Words());
  import("#@/tick\t9\nno word\nshi \t是\nshi \t是\tc=x d=1 t=1\nshi \t是\tc=1 d=1 t=10\n\t\t\t\n");
  import(std::string("PK\x03\x04\0\xff\t \t\n", 11));
  import(snapshot.substr(0, snapshot.find("#@/tick")));
  import(snapshot + "#@/tick\t18446744073709551615\n");
  Expect("what is no snapshot", std::to_string(records(session->Words())), std::to_string(count));
  Expect("changes nothing", first("ceshi"), "测侍");
  session.reset();
  std::filesystem::remove_all(there);

  // The prism cannot be written
  session.reset();
  const auto prism = std::filesystem::path(argv[2]) / "build";
  std::ofstream(prism / "file").put('x');
  std::filesystem::permissions(prism, std::filesystem::perms::owner_read | std::filesystem::perms::owner_exec);
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 1));
  Expect("without a prism", session ? Type(*session, "nihao").at(2) : "no engine", "你好");
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype_custom", 0, "zh=v"));
  Expect("instead of a scheme that cannot be written", session ? Type(*session, "nihao").at(2) : "no engine", "你好");
  std::filesystem::permissions(prism, std::filesystem::perms::owner_all);

  // The other ways of typing, see data/fanstype_stroke.schema.yaml and the two beside it
  const auto words_before = (session.reset(), session.reset(Session::Open(argv[1], argv[2], "fanstype", 0)), session->Words());
  TestStrokes(argv[1], argv[2], session);
  TestWubi(argv[1], argv[2], session);
  Expect("neither learns anything", session->Words() == words_before ? "yes" : "no", "yes");
  TestZhuyin(argv[1], argv[2], session);
  TestShortcuts(argv[1], argv[2], session);
  TestMixed(argv[1], argv[2], session);

  // Without its dictionary the engine must not start, whatever phrases there are: the app copies the dictionary anew then
  session.reset();
  std::ofstream(file) << "你\tni\t1\n";
  const auto broken = std::filesystem::path(argv[2]) / "broken", from = std::filesystem::path(argv[1]) / "build";
  std::filesystem::create_directories(broken / "build");
  for (const char* name : {"default.yaml", "fanstype.schema.yaml"})
    std::filesystem::copy_file(from / name, broken / "build" / name);
  session.reset(Session::Open(broken.c_str(), argv[2], "fanstype", 0));
  Expect("no dictionary", session ? "started" : "not started", "not started");
  std::ofstream(file) << "王\tgg\t1\n";
  std::filesystem::copy_file(from / "fanstype_wubi.schema.yaml", broken / "build" / "fanstype_wubi.schema.yaml");
  session.reset(Session::Open(broken.c_str(), argv[2], "fanstype_wubi", 0));
  Expect("nor that of Wubi", session ? "started" : "not started", "not started");
}
