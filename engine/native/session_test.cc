// Types on the compiled dictionary. Usage: session_test <shared directory> <empty user directory>
#include <cstdlib>
#include <iostream>
#include <memory>
#include <vector>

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
}  // namespace

int main(int, char* argv[]) {
  std::unique_ptr<Session> session(Session::Open(argv[1], argv[2]));
  if (!session) return std::cout << "FAIL the engine does not start" << std::endl, 1;

  auto out = Type(*session, "nihao");
  Expect("composition", out.at(1), "ni hao");
  Expect("first candidate", out.at(2), "你好");
  session->Select(0);
  Expect("chosen", Split(session->Output(1)).at(0), "你好");

  Expect("sentence", Type(*session, "jintiantianqizhenbucuo").at(2), "今天天气真不错");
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
  Expect("decimal point", Split(session->Output(1)).at(0), ".1");
  session->Clear();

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
  session.reset(Session::Open(argv[1], argv[2]));
  Expect("learned", Type(*session, "shishi").at(2), before.at(5));
}
