package memory

import (
	"archive/zip"
	"bytes"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"net/http"
	"os"
	"path/filepath"
	"strings"
)

const (
	maxRuleBytes       = 1 << 20
	maxBackupBytes     = 64 << 20
	maxBackupFileBytes = 2 << 20
)

func resolveRulesPath(homeDir, scope, fileName, cwd string) (string, error) {
	cleanName := strings.TrimSpace(fileName)
	if cleanName == "" {
		cleanName = "AGENTS.md"
	}
	if cleanName != "AGENTS.md" && cleanName != "GEMINI.md" {
		return "", errors.New("only AGENTS.md or GEMINI.md is supported")
	}
	switch strings.ToLower(strings.TrimSpace(scope)) {
	case "", "user", "global":
		if cleanName == "GEMINI.md" {
			return filepath.Join(homeDir, ".gemini", "GEMINI.md"), nil
		}
		return filepath.Join(homeDir, ".antigem", "AGENTS.md"), nil
	case "project":
		proj := normPath(cwd)
		if proj == "" || !filepath.IsAbs(proj) {
			return "", errors.New("select an active project folder first")
		}
		return filepath.Join(proj, cleanName), nil
	default:
		return "", fmt.Errorf("invalid rules scope %q", scope)
	}
}

func (m *Manager) handleRules(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query()
	target, err := resolveRulesPath(m.homeDir, q.Get("scope"), q.Get("file"), q.Get("cwd"))
	if err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]interface{}{"success": false, "error": err.Error()})
		return
	}
	switch r.Method {
	case http.MethodGet:
		data, readErr := os.ReadFile(target)
		reply(w, map[string]interface{}{
			"path":        target,
			"exists":      readErr == nil,
			"content":     string(data),
			"project_dir": filepath.Dir(target),
		}, nil)
	case http.MethodPut:
		var req struct {
			Content string `json:"content"`
		}
		if !decode(w, r, &req, maxRuleBytes) {
			return
		}
		if err := os.MkdirAll(filepath.Dir(target), 0o755); err != nil {
			reply(w, nil, err)
			return
		}
		if err := os.WriteFile(target, []byte(req.Content), 0o644); err != nil {
			reply(w, nil, err)
			return
		}
		reply(w, map[string]interface{}{
			"path":   target,
			"exists": true,
		}, nil)
	default:
		writeJSON(w, http.StatusMethodNotAllowed, map[string]interface{}{"success": false, "error": "GET or PUT required"})
	}
}

// ExportZip packages all memories and chat histories under m.root as a ZIP archive.
func (m *Manager) ExportZip() ([]byte, int, error) {
	m.mu.Lock()
	defer m.mu.Unlock()

	var buf bytes.Buffer
	zw := zip.NewWriter(&buf)
	count := 0
	if _, err := os.Stat(m.root); err == nil {
		err = filepath.WalkDir(m.root, func(p string, d fs.DirEntry, walkErr error) error {
			if walkErr != nil {
				return walkErr
			}
			if d.Type()&fs.ModeSymlink != 0 || d.IsDir() {
				return nil
			}
			rel, err := filepath.Rel(m.root, p)
			if err != nil {
				return err
			}
			rel = filepath.ToSlash(rel)
			if rel == "INDEX.md" || !strings.HasSuffix(strings.ToLower(rel), ".md") {
				return nil
			}
			info, err := d.Info()
			if err != nil || info.Size() > maxBackupFileBytes {
				return nil
			}
			data, err := os.ReadFile(p)
			if err != nil {
				return err
			}
			hdr, err := zip.FileInfoHeader(info)
			if err != nil {
				return err
			}
			hdr.Name = rel
			hdr.Method = zip.Deflate
			w, err := zw.CreateHeader(hdr)
			if err != nil {
				return err
			}
			if _, err := w.Write(data); err != nil {
				return err
			}
			count++
			return nil
		})
		if err != nil {
			_ = zw.Close()
			return nil, 0, err
		}
	}
	if err := zw.Close(); err != nil {
		return nil, 0, err
	}
	return buf.Bytes(), count, nil
}

// ImportZip restores memory and history Markdown files from a ZIP archive produced by ExportZip.
func (m *Manager) ImportZip(raw []byte) (imported int, skipped int, err error) {
	zr, err := zip.NewReader(bytes.NewReader(raw), int64(len(raw)))
	if err != nil {
		return 0, 0, fmt.Errorf("invalid backup zip: %w", err)
	}

	m.mu.Lock()
	defer m.mu.Unlock()

	var total int64
	for _, f := range zr.File {
		name := filepath.ToSlash(strings.TrimPrefix(strings.ReplaceAll(f.Name, "\\", "/"), "./"))
		if f.FileInfo().IsDir() || f.Mode()&fs.ModeSymlink != 0 || name == "INDEX.md" {
			continue
		}
		if !isSafeMemoryZipEntry(name) {
			skipped++
			continue
		}
		rc, err := f.Open()
		if err != nil {
			skipped++
			continue
		}
		data, readErr := io.ReadAll(io.LimitReader(rc, maxBackupFileBytes+1))
		_ = rc.Close()
		if readErr != nil || int64(len(data)) > maxBackupFileBytes {
			skipped++
			continue
		}
		total += int64(len(data))
		if total > maxBackupBytes {
			return imported, skipped, errors.New("backup archive exceeds 64 MB limit")
		}
		target := filepath.Join(m.root, filepath.FromSlash(name))
		cleanRoot := filepath.Clean(m.root) + string(os.PathSeparator)
		if !strings.HasPrefix(filepath.Clean(target), cleanRoot) {
			skipped++
			continue
		}
		if err := os.MkdirAll(filepath.Dir(target), 0o700); err != nil {
			return imported, skipped, err
		}
		if err := os.WriteFile(target, data, 0o600); err != nil {
			return imported, skipped, err
		}
		imported++
	}
	m.writeIndexLocked()
	return imported, skipped, nil
}

func isSafeMemoryZipEntry(name string) bool {
	if name == "" || strings.HasPrefix(name, "/") || !strings.HasSuffix(strings.ToLower(name), ".md") {
		return false
	}
	parts := strings.Split(name, "/")
	for _, part := range parts {
		if part == "" || part == "." || part == ".." {
			return false
		}
	}
	return parts[0] == "global" || parts[0] == "projects" || parts[0] == "history"
}

func (m *Manager) handleExport(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		writeJSON(w, http.StatusMethodNotAllowed, map[string]interface{}{"success": false, "error": "GET required"})
		return
	}
	zipBytes, count, err := m.ExportZip()
	if err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]interface{}{"success": false, "error": err.Error()})
		return
	}
	w.Header().Set("Content-Type", "application/zip")
	w.Header().Set("Content-Disposition", `attachment; filename="cinecode-memory-backup.zip"`)
	w.Header().Set("X-Memory-Count", fmt.Sprintf("%d", count))
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(zipBytes)
}

func (m *Manager) handleImport(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeJSON(w, http.StatusMethodNotAllowed, map[string]interface{}{"success": false, "error": "POST required"})
		return
	}
	data, err := io.ReadAll(io.LimitReader(r.Body, maxBackupBytes+1))
	if err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]interface{}{"success": false, "error": err.Error()})
		return
	}
	if int64(len(data)) > maxBackupBytes {
		writeJSON(w, http.StatusBadRequest, map[string]interface{}{"success": false, "error": "backup file too large (max 64 MB)"})
		return
	}
	imported, skipped, err := m.ImportZip(data)
	reply(w, map[string]interface{}{
		"imported": imported,
		"skipped":  skipped,
	}, err)
}
