// One-time init hook; inputs are staged privately by install-jenkins-backup.py.
import jenkins.model.Jenkins
import groovy.json.JsonOutput
import com.cloudbees.plugins.credentials.CredentialsScope
import com.cloudbees.plugins.credentials.SystemCredentialsProvider
import com.cloudbees.plugins.credentials.domains.Domain
import com.cloudbees.jenkins.plugins.sshcredentials.impl.BasicSSHUserPrivateKey
import org.jenkinsci.plugins.plaincredentials.impl.StringCredentialsImpl
import hudson.util.Secret
import org.jenkinsci.plugins.workflow.job.WorkflowJob
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition

def jenkins = Jenkins.get()
def inputs = new File(jenkins.rootDir, 'backup-setup-private')
def marker = new File(jenkins.rootDir, 'snapvocab-db-backup-setup.complete')
if (!inputs.exists()) return
try {
    def store = SystemCredentialsProvider.getInstance().getStore()
    def domain = Domain.global()
    def keyId = 'oracle-db-backup-ssh'
    def hostsId = 'oracle-db-backup-known-hosts'
    def job = jenkins.getItem('snapvocab-db-backup')
    if (job == null) {
        assert !store.getCredentials(domain).any { it.id in [keyId, hostsId] } : 'Credential IDs already exist'
        def key = new BasicSSHUserPrivateKey(CredentialsScope.GLOBAL, keyId, 'ubuntu',
            new BasicSSHUserPrivateKey.DirectEntryPrivateKeySource(new File(inputs, 'id_ed25519').text),
            '', 'Oracle SSH for inline database backup pipeline')
        def hosts = new StringCredentialsImpl(CredentialsScope.GLOBAL, hostsId,
            'Pinned Oracle SSH host key', Secret.fromString(new File(inputs, 'known_hosts').text))
        assert store.addCredentials(domain, key)
        assert store.addCredentials(domain, hosts)
        job = jenkins.createProject(WorkflowJob, 'snapvocab-db-backup')
    }
    assert !job.isBuilding() : 'Backup job is running'
    job.setDescription('Daily MariaDB backup at 07:00 Asia/Ho_Chi_Minh. Three stages: prepare, dump/gzip, upload to private MinIO. Commands are visible in Configure > Pipeline and run on Oracle via SSH. No checksum or download verification. Build Now runs a manual backup. Jenkins downtime requires a manual catch-up.')
    job.setDefinition(new CpsFlowDefinition(new File(inputs, 'Jenkinsfile').text, true))
    job.save()
    marker.text = JsonOutput.toJson([success: true, job: job.name]) + '\n'
    assert job.scheduleBuild2(10) != null : 'Could not schedule verification build'
    println('SnapVocab database backup job configured; verification build queued.')
} finally {
    // Remove the unencrypted private key even if setup fails.
    inputs.deleteDir()
}
