#include "session.h"

namespace {
constexpr int kNoKey = 0xffffff;  // XK_VoidSymbol

void Append(std::string* out, const char* text) {
  if (text) *out += text;
  *out += '\0';
}
}  // namespace

Session* Session::Open(const char* shared_dir, const char* user_dir) {
  RimeApi* api = rime_get_api();
  RIME_STRUCT(RimeTraits, traits);
  traits.shared_data_dir = shared_dir;
  traits.user_data_dir = user_dir;
  traits.distribution_name = "Fan's Type";
  traits.distribution_code_name = "fanstype";
  traits.distribution_version = "1";
  traits.app_name = "rime.fanstype";
  traits.min_log_level = 2;
  traits.log_dir = "";
  static bool is_set_up = false;
  if (!is_set_up) api->setup(&traits);
  is_set_up = true;
  api->initialize(&traits);
  RimeSessionId id = api->create_session();
  if (!id) return nullptr;
  Session* session = new Session(api, id);
  // A session without its dictionary still exists, but offers nothing
  for (char key : {'n', 'i'}) session->Process(key);
  bool works = !session->Candidates(0, 1).empty();
  session->Clear();
  if (works) return session;
  delete session;
  return nullptr;
}

Session::~Session() {
  api_->destroy_session(id_);
  api_->finalize();
}

bool Session::Process(int key) { return api_->process_key(id_, key, 0); }

void Session::Select(int index) { api_->select_candidate(id_, index); }

void Session::Commit() { api_->commit_composition(id_); }

void Session::Clear() { api_->clear_composition(id_); }

void Session::SetPrivate(bool is_private) { api_->set_option(id_, "private_mode", is_private); }

void Session::Flush() { Process(kNoKey); }

std::string Session::Output(int count) {
  std::string out;
  RIME_STRUCT(RimeCommit, commit);
  if (api_->get_commit(id_, &commit)) {
    Append(&out, commit.text);
    api_->free_commit(&commit);
  } else {
    Append(&out, nullptr);
  }
  RIME_STRUCT(RimeContext, context);
  if (api_->get_context(id_, &context)) {
    Append(&out, context.composition.preedit);
    api_->free_context(&context);
  } else {
    Append(&out, nullptr);
  }
  return out + Candidates(0, count);
}

std::string Session::Candidates(int from, int count) {
  std::string out;
  RimeCandidateListIterator iterator = {};
  if (count <= 0 || !api_->candidate_list_from_index(id_, &iterator, from)) return out;
  while (count-- > 0 && api_->candidate_list_next(&iterator)) Append(&out, iterator.candidate.text);
  api_->candidate_list_end(&iterator);
  return out;
}
