"""Publication fault controls: remote writes are simulated; real uploads remain separately qualified."""

import copy
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, patch
import urllib.error
import zipfile
from tools import provider_recovery as recovery

from tools import publish_providers as publish
from tools.provider_adapters import Modrinth, Curseforge
from tools.provider_http import Http, HttpFailure, Refused, UnknownWrite, multipart
from tools.provider_state import Github, GithubState
from tools.targets import artifact_names, load_targets

ROOT = Path(__file__).resolve().parents[2]


class State:
    def __init__(self):
        self.records = {}
        self.revisions = {}
        self.fail_write = False

    def read(self, key):
        return copy.deepcopy(self.records.get(key)), self.revisions.get(key)

    def write(self, key, value, expected):
        if self.fail_write or self.revisions.get(key) != expected:
            raise Refused('Concurrent state changed')
        self.records[key] = copy.deepcopy(value)
        self.revisions[key] = (expected or 0) + 1
        return self.revisions[key]


class Adapter:
    def __init__(self):
        self.value = None
        self.writes = 0
        self.lost_ack = False
        self.hidden = False
        self.rejected = False
        self.preparation_failure = False
        self.before_write = None

    def reconcile(self, entry, receipt):
        return None if self.hidden else self.value

    def prepare(self, entry):
        if self.preparation_failure:
            raise Refused('Required relationship unavailable')
        return {'unchanged': True}

    def create(self, entry, data, metadata):
        self.writes += 1
        if self.before_write:
            self.before_write()
        if self.rejected:
            raise HttpFailure(400, 'POST')
        self.value = {'id': 'original-id'}
        if self.lost_ack:
            raise UnknownWrite('response lost')
        return self.value['id']

    def verify_public(self, entry, value):
        return {'state': 'public', 'url': 'https://cdn.modrinth.com/exact.jar'}


class Recovery(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.directory = Path(self.temp.name)
        (self.directory / 'exact.jar').write_bytes(b'exact bytes')
        self.entry = {'key': 'a' * 64, 'intentDigest': 'b' * 64, 'filename': 'exact.jar'}
        self.state, self.adapter = State(), Adapter()

    def run_entry(self, mode='publish'):
        return publish.promote(self.entry, self.adapter, self.state, self.directory, mode)

    def test_before_remote_entry_submitting_is_already_durable(self):
        self.adapter.before_write = lambda: self.assertEqual(self.state.records['a' * 64]['state'], 'submitting')
        self.assertEqual(self.run_entry()['state'], 'public')
        self.assertEqual(self.adapter.writes, 1)

    def test_verified_private_delivery_reuses_original_id_without_another_upload(self):
        self.adapter.verify_public = Mock(return_value={'state': 'verified', 'anonymousVisible': False})
        first = self.run_entry()
        second = self.run_entry(mode='verify')
        self.assertEqual(first['providerId'], second['providerId'])
        self.assertEqual(second['state'], 'verified')
        self.assertEqual(self.adapter.writes, 1)

    def test_matching_success_is_reused_without_second_upload(self):
        self.run_entry()
        self.run_entry()
        self.assertEqual(self.adapter.writes, 1)

    def test_changed_metadata_or_bytes_cannot_reuse_prior_identity(self):
        self.run_entry()
        self.entry['intentDigest'] = 'c' * 64
        with self.assertRaisesRegex(Refused, 'intent conflicts'):
            self.run_entry()
        self.assertEqual(self.adapter.writes, 1)

    def test_lost_ack_reconciles_original_id_without_recreation(self):
        self.adapter.lost_ack = True
        with self.assertRaises(UnknownWrite):
            self.run_entry()
        self.assertEqual(self.state.records['a' * 64]['state'], 'unknown')
        self.assertEqual(self.run_entry()['providerId'], 'original-id')
        self.assertEqual(self.adapter.writes, 1)

    def test_lost_ack_and_hidden_remote_entry_remain_held(self):
        self.adapter.lost_ack = True
        with self.assertRaises(UnknownWrite):
            self.run_entry()
        self.adapter.hidden = True
        for mode in ('publish', 'reconcile', 'verify'):
            with self.assertRaisesRegex(Refused, 'never create again'):
                self.run_entry(mode)
        self.assertEqual(self.adapter.writes, 1)

    def test_pending_accepted_id_cannot_be_recreated(self):
        self.adapter.hidden = True
        record = self.run_entry()
        self.assertEqual((record['state'], record['providerId']), ('pending', 'original-id'))
        with self.assertRaises(Refused):
            self.run_entry()
        self.assertEqual(self.adapter.writes, 1)

    def test_new_verification_replaces_obsolete_pending_reason(self):
        self.adapter.hidden = True
        pending = self.run_entry()
        self.assertIn('not yet readable', pending['reason'])
        self.adapter.hidden = False
        current = self.run_entry('verify')
        self.assertEqual(current['state'], 'public')
        self.assertNotIn('reason', current)
        self.assertEqual(current['providerId'], pending['providerId'])
        self.assertEqual(current['submittedMetadata'], pending['submittedMetadata'])
        self.assertEqual(self.adapter.writes, 1)

    def test_required_relation_failure_enters_no_upload_and_mutates_no_state(self):
        self.adapter.preparation_failure = True
        with self.assertRaises(Refused):
            self.run_entry()
        self.assertEqual(self.adapter.writes, 0)
        self.assertEqual(self.state.records, {})

    def test_failed_durable_state_write_prevents_creation(self):
        self.state.fail_write = True
        with self.assertRaises(Refused):
            self.run_entry()
        self.assertEqual(self.adapter.writes, 0)

    def test_verify_never_creates_missing_publication(self):
        with self.assertRaises(Refused):
            self.run_entry('verify')
        self.assertEqual(self.adapter.writes, 0)

    def test_provider_partial_success_remains_when_second_provider_fails(self):
        first = self.run_entry()
        other = copy.deepcopy(self.entry)
        other['key'] = 'f' * 64
        failing = Adapter()
        failing.rejected = True
        with self.assertRaises(HttpFailure):
            publish.promote(other, failing, self.state, self.directory, 'publish')
        self.assertEqual(self.state.records['a' * 64], first)
        self.assertEqual(self.state.records['f' * 64]['rejectionStatus'], 400)
        self.run_entry()
        self.assertEqual(self.adapter.writes, 1)

    def test_two_captured_attempts_cannot_both_claim_submission(self):
        a, av = self.state.read(self.entry['key'])
        b, bv = self.state.read(self.entry['key'])
        self.state.write(self.entry['key'], {'state': 'submitting'}, av)
        with self.assertRaises(Refused):
            self.state.write(self.entry['key'], {'state': 'submitting'}, bv)
        self.assertIsNone(a)
        self.assertIsNone(b)


class Planning(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.directory = Path(self.temp.name)
        self.settings = publish.config(ROOT / 'release-providers.json')
        targets = load_targets(ROOT)
        self.files = {n: ('data:' + n).encode() for t in targets for n in artifact_names(t, '1.2.3').values()}
        self.files['reform-1.2.3-source.zip'] = b'archive, not executable code'
        for algorithm, filename in [('sha256', 'SHA256SUMS'), ('sha512', 'SHA512SUMS')]:
            self.files[filename] = ''.join(hashlib.new(algorithm, data).hexdigest() + '  ' + n + '\n'
                                          for n, data in sorted(self.files.items()) if not n.endswith('SUMS')).encode()
        self.release = {'id': 99, 'draft': False, 'published_at': '2026-12-05', 'tag_name': 'v1.2.3',
                        'body': 'Inspected notes\n', 'prerelease': False,
                        'assets': [{'name': name, 'state': 'uploaded', 'size': len(data),
                                    'browser_download_url': 'https://github.com/exact/' + name}
                                   for name, data in self.files.items()]}
        self.github = Mock()
        self.github.repository = 'fixture/reform'
        self.github.api.side_effect = lambda path: self.release if path.startswith('releases/') else {'sha': 'f' * 40}
        self.github.source.side_effect = lambda path, revision: (b'mod_version=1.2.3\n' if path == 'gradle.properties'
                                                               else (ROOT / path).read_bytes())
        self.github.http.download.side_effect = lambda url, expected=None: self.files[url.rsplit('/', 1)[-1]]

    def plan(self):
        return publish.plan(self.github, self.settings, 'v1.2.3', self.directory)

    def test_four_original_targets_have_eight_explicit_provider_intents(self):
        result = self.plan()
        self.assertEqual(len(result['entries']), 8)
        self.assertEqual(len({e['key'] for e in result['entries']}), 8)
        for entry in result['entries']:
            self.assertFalse(entry['filename'].endswith('-sources.jar'))
            if entry['provider'] == 'modrinth':
                self.assertEqual(entry['metadata']['environment'], 'client_or_server_prefers_both')
                required = [d for d in entry['metadata']['dependencies'] if d['dependency_type'] == 'required']
                self.assertEqual(len(required), int(entry['metadata']['loaders'] == ['fabric']))
        self.assertEqual(self.github.source.call_args_list[0].args[1], 'f' * 40)

    def test_asset_corruption_cannot_reach_publication(self):
        name = next(n for n in self.files if n.endswith('.jar'))
        self.files[name] += b'corrupt'
        with self.assertRaisesRegex(Refused, 'hash|length'):
            self.plan()

    def test_retained_asset_is_not_trusted_without_rehashing(self):
        self.plan()
        name = next(n for n in self.files if n.endswith('.jar'))
        (self.directory / name).write_bytes(b'changed')
        with self.assertRaisesRegex(Refused, 'conflicts'):
            self.plan()

    def test_unexpected_development_jar_refuses_entire_selection(self):
        self.release['assets'].append({'name': 'reform-dev.jar'})
        with self.assertRaisesRegex(Refused, 'unexpected'):
            self.plan()

    def test_incomplete_manifest_refuses(self):
        self.files['SHA512SUMS'] = self.files['SHA512SUMS'].splitlines(keepends=True)[0]
        with self.assertRaisesRegex(Refused, 'complete'):
            self.plan()

    def test_draft_release_is_not_publishable(self):
        self.release['draft'] = True
        with self.assertRaisesRegex(Refused, 'already published'):
            self.plan()

    def test_unknown_configuration_key_cannot_be_ignored(self):
        value = copy.deepcopy(self.settings)
        value['unknown_provider'] = {'projectId': 12}
        path = self.directory / 'config.json'
        path.write_text(json.dumps(value))
        with self.assertRaises(Refused):
            publish.config(path)

    def test_remote_metadata_and_hash_conflicts_are_refused(self):
        entry = next(e for e in self.plan()['entries'] if e['provider'] == 'modrinth')
        metadata = entry['metadata']
        value = {**metadata, 'id': 'one', 'files': [{'filename': entry['filename'], 'primary': True,
                  'size': entry['size'], 'hashes': {'sha512': entry['sha512']}}]}
        adapter = Modrinth(Mock(), 'token')
        adapter.compare(value, entry)
        for key, replacement in [('environment', 'client_only'), ('version_type', 'alpha'),
                                 ('loaders', ['forge']), ('dependencies', [])]:
            changed = copy.deepcopy(value)
            changed[key] = replacement
            if key == 'dependencies' and not value[key]:
                changed[key] = [{'project_id': 'wrong', 'dependency_type': 'required'}]
            with self.subTest(key=key), self.assertRaises(Refused):
                adapter.compare(changed, entry)
        changed = copy.deepcopy(value)
        changed['files'][0]['hashes']['sha512'] = '0' * 128
        with self.assertRaisesRegex(Refused, 'hash conflict'):
            adapter.compare(changed, entry)

    def test_modrinth_private_project_still_requires_exact_download(self):
        entry = next(e for e in self.plan()['entries'] if e['provider'] == 'modrinth')
        adapter = Modrinth(Mock(), 'token')
        adapter.api = Mock(side_effect=HttpFailure(404, 'GET'))
        value = {'id': 'one', 'status': 'listed', 'files': [{'url': 'https://cdn.modrinth.com/exact.jar'}]}
        result = adapter.verify_public(entry, value)
        self.assertEqual(result['state'], 'verified')
        self.assertFalse(result['anonymousVisible'])
        adapter.http.download.assert_called_once_with(value['files'][0]['url'],
                                                     {'sha256': entry['sha256'], 'sha512': entry['sha512']})
        adapter.http.download.side_effect = Refused('Downloaded file hash differs')
        with self.assertRaisesRegex(Refused, 'hash differs'):
            adapter.verify_public(entry, value)

    def test_modrinth_unreleased_version_is_not_verified_through_private_access(self):
        entry = next(e for e in self.plan()['entries'] if e['provider'] == 'modrinth')
        adapter = Modrinth(Mock(), 'token')
        for status in ('draft', 'scheduled', 'archived', 'unknown'):
            with self.subTest(status=status), self.assertRaisesRegex(Refused, 'not released'):
                adapter.verify_public(entry, {'status': status})
        adapter.http.download.assert_not_called()

    def test_modrinth_changed_public_url_requires_its_own_download(self):
        entry = next(e for e in self.plan()['entries'] if e['provider'] == 'modrinth')
        adapter = Modrinth(Mock(), 'token')
        original = {'id': 'one', 'status': 'listed', 'files': [{'url': 'https://cdn.modrinth.com/original.jar'}]}
        public = {**original, 'files': [{'url': 'https://cdn.modrinth.com/public.jar'}]}
        adapter.api = Mock(side_effect=[{}, public])
        adapter.compare = Mock()
        adapter.http.download.side_effect = [b'exact', Refused('Downloaded file hash differs')]
        with self.assertRaisesRegex(Refused, 'hash differs'):
            adapter.verify_public(entry, original)
        self.assertEqual(adapter.http.download.call_count, 2)

    def test_modrinth_project_rejection_is_not_private_verification_success(self):
        adapter = Modrinth(Mock(), 'token')
        for status in ('rejected', 'withheld'):
            adapter.api = Mock(return_value={'id': 'project', 'status': status})
            with self.subTest(status=status), self.assertRaisesRegex(Refused, 'rejected or withheld'):
                adapter.preflight('project')

    def test_curseforge_java_readback_is_excluded_without_relaxing_other_metadata(self):
        entry = next(e for e in self.plan()['entries'] if e['provider'] == 'curseforge')
        adapter = Curseforge(Mock(), 'author', 'catalog')
        adapter.catalog = Mock(return_value={'data': entry['metadata']['changelog']})
        value = {'id': 42, 'modId': entry['projectId'], 'fileName': entry['filename'],
                 'displayName': entry['metadata']['displayName'], 'fileLength': entry['size'],
                 'releaseType': {'release': 1, 'beta': 2, 'alpha': 3}[entry['metadata']['releaseType']],
                 'gameVersions': [n for n in entry['gameVersionNames'] if not n.startswith('Java ')],
                 'dependencies': [{'modId': d['projectID'], 'relationType': adapter.RELATIONS[d['kind']]}
                                  for d in entry['relations']],
                 'hashes': [{'algo': 1, 'value': entry['sha1']}]}
        original = copy.deepcopy(entry)
        adapter.compare(value, entry)
        adapter.compare({**value, 'gameVersions': value['gameVersions'] + ['Java 21']}, entry)
        self.assertEqual(entry, original)
        self.assertTrue(any(kind == 'Java' for _, kind in entry['gameVersionTypes']))
        for tags in (value['gameVersions'][:-1], value['gameVersions'] + ['Forge']):
            with self.subTest(tags=tags), self.assertRaisesRegex(Refused, 'game/loader/environment') as caught:
                adapter.compare({**value, 'gameVersions': tags}, entry)
            self.assertFalse(any(n.startswith('Java ') for n in caught.exception.details['expectedGameVersionNames']))

    def test_curseforge_processing_record_is_not_compared_as_final_metadata(self):
        entry = next(e for e in self.plan()['entries'] if e['provider'] == 'curseforge')
        provider = Curseforge(Mock(), 'author', 'catalog')
        value = {'id': 42, 'modId': entry['projectId'], 'fileName': entry['filename'],
                 'displayName': entry['metadata']['displayName'], 'fileLength': entry['size'],
                 'releaseType': 1, 'fileStatus': 1, 'gameVersions': [], 'hashes': [], 'dependencies': []}
        provider.preflight = Mock()
        provider.inventory = Mock(return_value=[value])
        provider.catalog = Mock(return_value={'data': value})
        observed = provider.reconcile(entry, {'providerId': 42})
        self.assertEqual(provider.verify_public(entry, observed)['state'], 'pending')
        provider.http.download.assert_not_called()
        value['fileName'] = 'other.jar'
        with self.assertRaisesRegex(Refused, 'identity conflict'):
            provider.reconcile(entry, {'providerId': 42})
        value['fileName'] = entry['filename']
        value['fileStatus'] = 5
        self.assertEqual(provider.verify_public(entry, provider.reconcile(entry, {'providerId': 42}))['state'], 'rejected')
        value['fileStatus'] = 4
        with self.assertRaisesRegex(Refused, 'game/loader/environment'):
            provider.reconcile(entry, {'providerId': 42})

    def test_tag_moving_during_plan_is_refused(self):
        count = 0
        def api(path):
            nonlocal count
            if path.startswith('releases/'):
                return self.release
            count += 1
            return {'sha': ('f' if count == 1 else 'e') * 40}
        self.github.api.side_effect = api
        with self.assertRaisesRegex(Refused, 'changed during verification'):
            self.plan()

    def test_matching_bytes_under_another_name_are_a_conflict_not_absence(self):
        entry = next(e for e in self.plan()['entries'] if e['provider'] == 'modrinth')
        value = {**entry['metadata'], 'id': 'existing', 'version_number': 'renamed',
                 'files': [{'filename': 'renamed.jar', 'primary': True,
                            'size': entry['size'], 'hashes': {'sha512': entry['sha512']}}]}
        adapter = Modrinth(Mock(), 'token')
        adapter.preflight = Mock()
        adapter.api = Mock(side_effect=lambda path: [value] if path.startswith('project/') else value)
        with self.assertRaisesRegex(Refused, 'metadata conflict'):
            adapter.reconcile(entry, {})

    def test_known_provider_id_cannot_silently_adopt_another_identical_entry(self):
        entry = next(e for e in self.plan()['entries'] if e['provider'] == 'modrinth')
        value = {**entry['metadata'], 'id': 'another', 'files': []}
        adapter = Modrinth(Mock(), 'token')
        adapter.preflight = Mock()
        adapter.api = Mock(return_value=[value])
        with self.assertRaisesRegex(Refused, 'original acknowledged ID'):
            adapter.reconcile(entry, {'providerId': 'original'})

    def test_checksums_reject_duplicate_entries_and_path_escape(self):
        for data in [(b'a' * 64 + b'  ../outside.jar\n'),
                     (b'a' * 64 + b'  file.jar\n') * 2]:
            with self.assertRaises(Refused):
                publish.checksums(data, 'sha256', {'file.jar'})


class Boundaries(unittest.TestCase):
    def test_json_roundtrip_readback_accepts_equal_tuple_and_array_encodings(self):
        value = {'intent': {'gameVersionTypes': [('1.21.1', 'Minecraft 1.21')]}, 'state': 'submitting'}
        github = Mock()
        state = GithubState(github)
        state.read = Mock(return_value=(json.loads(json.dumps(value)), 'confirmed-blob-sha'))
        self.assertEqual(state.write('a' * 64, value, None), 'confirmed-blob-sha')

    def test_json_readback_still_rejects_changed_metadata(self):
        state = GithubState(Mock())
        state.read = Mock(return_value=({'gameVersions': [1, 3]}, 'changed'))
        with self.assertRaisesRegex(Refused, 'read-back differs'):
            state.write('a' * 64, {'gameVersions': [1, 2]}, None)

    def test_github_repository_root_has_no_empty_path_suffix(self):
        http = Mock()
        github = Github(http, 'owner/repo', 'token')
        github.api('')
        self.assertEqual(http.json.call_args.args[1], 'https://api.github.com/repos/owner/repo')
        github.api('git/ref/heads/main')
        self.assertEqual(http.json.call_args.args[1], 'https://api.github.com/repos/owner/repo/git/ref/heads/main')

    def test_non_idempotent_timeout_is_never_retried(self):
        http = Http(sleep=lambda _: None)
        http.opener = Mock()
        http.opener.open.side_effect = urllib.error.URLError('no response')
        with self.assertRaises(UnknownWrite):
            http.request('POST', 'https://api.modrinth.com/v2/version', data=b'exact request')
        self.assertEqual(http.opener.open.call_count, 1)

    def test_rejected_upload_cannot_remove_relationship_or_retry(self):
        http = Mock()
        http.request.side_effect = HttpFailure(400, 'POST')
        provider = Modrinth(http, 'token')
        metadata = {'dependencies': [{'project_id': 'required', 'dependency_type': 'required'}]}
        with self.assertRaises(HttpFailure):
            provider.create({'filename': 'exact.jar'}, b'exact', metadata)
        self.assertEqual(http.request.call_count, 1)
        self.assertIn(b'"dependency_type": "required"', http.request.call_args.args[3])
        self.assertEqual(metadata['dependencies'][0]['dependency_type'], 'required')

    def test_authenticated_api_redirect_is_not_followed(self):
        http = Http()
        http.opener = Mock()
        http.opener.open.side_effect = urllib.error.HTTPError('https://api.modrinth.com', 302, '',
                                                             {'Location': 'https://elsewhere.invalid'}, io.BytesIO())
        with self.assertRaises(HttpFailure):
            http.request('GET', 'https://api.modrinth.com/v2/user', {'Authorization': 'private-token'})
        self.assertEqual(http.opener.open.call_count, 1)

    def test_download_redirects_have_no_authorization(self):
        http = Http()
        http.request = Mock(side_effect=[HttpFailure(302, 'GET', 'https://release-assets.githubusercontent.com/exact'), b'jar'])
        self.assertEqual(http.download('https://github.com/owner/repo/releases/download/tag/exact.jar'), b'jar')
        for call in http.request.call_args_list:
            self.assertEqual(len(call.args), 2)

    def test_read_retries_are_bounded(self):
        http = Http(sleep=lambda _: None)
        http.opener = Mock()
        http.opener.open.side_effect = urllib.error.URLError('no response')
        with self.assertRaises(Refused):
            http.request('GET', 'https://api.modrinth.com/v2/version/one')
        self.assertEqual(http.opener.open.call_count, 3)

    def test_server_error_after_post_is_unknown(self):
        http = Http()
        http.opener = Mock()
        http.opener.open.side_effect = urllib.error.HTTPError('https://api.modrinth.com', 503, '', {}, io.BytesIO())
        with self.assertRaises(UnknownWrite):
            http.request('POST', 'https://api.modrinth.com/v2/version', data=b'exact')
        self.assertEqual(http.opener.open.call_count, 1)

    def test_multipart_rejects_filename_header_injection(self):
        with self.assertRaises(Refused):
            multipart('data', {}, 'bad\r\nfile.jar', b'jar')

    def test_missing_catalog_key_is_not_replaced_by_upload_token(self):
        provider = Curseforge(Mock(), 'upload-token', None)
        with self.assertRaisesRegex(Refused, 'CURSEFORGE_API_TOKEN'):
            provider.preflight(12)

    def test_incomplete_curseforge_pagination_is_not_absence(self):
        provider = Curseforge(Mock(), 'upload-token', 'read-key')
        provider.catalog = Mock(return_value={'data': [], 'pagination': {'index': 0, 'resultCount': 0, 'totalCount': 3}})
        with self.assertRaisesRegex(Refused, 'ended early'):
            provider.inventory(12)

    def test_curseforge_duplicate_target_tags_are_not_guessed(self):
        provider = Curseforge(Mock(), 'upload-token', 'read-key')
        provider.author = Mock(side_effect=lambda path: ([{'id': 1, 'name': '1.21.1', 'gameVersionTypeID': 7},
                                                         {'id': 2, 'name': '1.21.1', 'gameVersionTypeID': 7}]
                                                         if path == 'game/versions' else [{'id': 7, 'name': 'Minecraft 1.21'}]))
        with self.assertRaisesRegex(Refused, 'uniquely'):
            provider.prepare({'gameVersionTypes': [('1.21.1', 'Minecraft 1.21')], 'relations': []})

    def test_provider_rejection_is_distinct_from_pending_review(self):
        provider = Curseforge(Mock(), 'author', 'catalog')
        for status in (2, 5, 6, 15):
            self.assertEqual(provider.verify_public({}, {'fileStatus': status})['state'], 'rejected')
        for status in (7, 8, 12):
            self.assertEqual(provider.verify_public({}, {'fileStatus': status})['state'], 'withdrawn')
        self.assertEqual(provider.verify_public({}, {'fileStatus': 3})['state'], 'pending')
        provider.http.download.assert_not_called()

    def test_approved_and_released_files_both_require_exact_public_download(self):
        provider = Curseforge(Mock(), 'author', 'catalog')
        entry = {'sha256': 'a' * 64, 'sha512': 'b' * 128}
        for status in (4, 10):
            value = {'fileStatus': status, 'isAvailable': True, 'downloadUrl': 'https://edge.forgecdn.net/exact.jar'}
            self.assertEqual(provider.verify_public(entry, value)['state'], 'public')
        self.assertEqual(provider.http.download.call_count, 2)
        provider.http.download.assert_called_with('https://edge.forgecdn.net/exact.jar',
                                                 {'sha256': 'a' * 64, 'sha512': 'b' * 128})

    def test_approved_record_with_unavailable_download_is_not_public(self):
        http = Mock()
        http.download.side_effect = HttpFailure(404, 'GET')
        provider = Curseforge(http, 'author', 'catalog')
        self.assertEqual(provider.verify_public({'sha256': 'a', 'sha512': 'b'},
                         {'fileStatus': 4, 'isAvailable': True, 'downloadUrl': 'https://edge.forgecdn.net/exact.jar'})['state'], 'pending')

    def test_ledger_cas_conflict_refuses_without_forcing_branch(self):
        github = Mock()
        github.api.side_effect = HttpFailure(409, 'PUT')
        with self.assertRaisesRegex(Refused, 'Another attempt'):
            GithubState(github).write('a' * 64, {'state': 'submitting'}, 'previous-file-sha')
        self.assertEqual(github.api.call_args.args[1], 'PUT')


class ProvenPreEntryRecovery(unittest.TestCase):
    def setUp(self):
        self.entry = {'provider': 'curseforge', 'target': 'neoforge-1_21_1', 'key': 'a' * 64,
                      'intentDigest': 'b' * 64}
        self.publication = {'tag': 'v1.2.3', 'releaseId': 99, 'sourceRevision': 'product'}
        self.record = {'state': 'submitting', 'intentDigest': self.entry['intentDigest'],
                       'observedAt': '2026-12-05T10:00:10Z'}
        self.state = State()
        self.state.path = lambda key: 'publications/' + key + '.json'
        self.state.write(self.entry['key'], self.record, None)
        self.run = {'status': 'completed', 'conclusion': 'failure', 'run_attempt': 1,
                    'head_sha': recovery.SOURCE, 'path': '.github/workflows/providers.yml',
                    'head_repository': {'full_name': 'owner/repo'},
                    'run_started_at': '2026-12-05T10:00:00Z', 'updated_at': '2026-12-05T10:00:20Z'}
        self.finding = {**self.entry, 'state': 'held', 'reason': recovery.REASON}
        self.history = [{'commit': {'committer': {'date': '2026-12-05T10:00:11Z'}}}]
        self.github = Mock()
        self.github.repository = 'owner/repo'
        self.github.source.return_value = b'reviewed source'
        witnesses = {'reviewed.py': hashlib.sha256(b'reviewed source').hexdigest()}
        self.addCleanup(patch.stopall)
        patch.object(recovery, 'WITNESSES', witnesses).start()

    def invoke(self):
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, 'w') as z:
            z.writestr('v1.2.3/result.json', json.dumps({'tag': 'v1.2.3', 'mode': 'publish', 'results': [self.finding]}))
            z.writestr('v1.2.3/plan.json', json.dumps({**self.publication, 'entries': [self.entry]}))
        raw = buf.getvalue()
        def api(path):
            if path.startswith('commits?'):
                return self.history
            if '/artifacts?' in path:
                return {'total_count': 1, 'artifacts': [{'name': 'provider-results-123-1', 'id': 55,
                        'expired': False, 'digest': 'sha256:' + hashlib.sha256(raw).hexdigest()}]}
            return self.run
        self.github.api.side_effect = api
        with patch.object(recovery.subprocess, 'check_output', return_value=raw):
            return recovery.recover_pre_entry(self.github, self.state, self.publication, [self.entry], 123)

    def test_proven_pre_entry_refusal_is_recovered_without_provider_calls(self):
        result = self.invoke()
        self.assertEqual(result[0]['state'], 'not_entered')
        self.assertEqual(self.state.records[self.entry['key']]['recovery']['originalBlobSha'], 1)
        self.assertEqual(self.state.revisions[self.entry['key']], 2)
        self.invoke()
        self.assertEqual(self.state.revisions[self.entry['key']], 2)

    def test_accepted_id_cannot_be_reset(self):
        self.state.records[self.entry['key']]['providerId'] = 456
        with self.assertRaises(Refused): self.invoke()
        self.assertEqual(self.state.revisions[self.entry['key']], 1)

    def test_a_later_attempt_or_state_write_blocks_recovery(self):
        self.history *= 2
        with self.assertRaises(Refused): self.invoke()
        self.assertEqual(self.state.revisions[self.entry['key']], 1)

    def test_unknown_upload_failure_cannot_masquerade_as_pre_entry(self):
        self.finding['reason'] = 'POST response lost'
        with self.assertRaises(Refused): self.invoke()
        self.assertEqual(self.state.revisions[self.entry['key']], 1)

    def test_other_source_or_rerun_is_not_admitted(self):
        self.run['head_sha'] = 'unqualified'
        with self.assertRaises(Refused): self.invoke()
        self.run['head_sha'] = recovery.SOURCE
        self.run['run_attempt'] = 2
        with self.assertRaises(Refused): self.invoke()
        self.assertEqual(self.state.revisions[self.entry['key']], 1)


if __name__ == '__main__':
    unittest.main()
